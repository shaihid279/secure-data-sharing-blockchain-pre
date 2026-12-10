package com.securedata.sdshare.web;

import com.securedata.sdshare.model.Device;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.DeviceService;
import com.securedata.sdshare.service.IotSimulatorService;
import com.securedata.sdshare.service.UserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Controller
@RequestMapping("/owner/devices")
public class DeviceController {

    private final UserService users;
    private final DeviceService devices;

    public DeviceController(UserService users, DeviceService devices) {
        this.users = users;
        this.devices = devices;
    }

    @GetMapping
    public String list(@AuthenticationPrincipal AppUserDetails principal, Model model) {
        User me = users.requireActive(principal.getId());
        List<Device> mine = devices.ownedBy(me);
        Map<Long, Integer> buffered = new HashMap<>();
        mine.forEach(d -> buffered.put(d.getId(), devices.buffered(d.getId())));
        model.addAttribute("devices", mine);
        model.addAttribute("buffered", buffered);
        model.addAttribute("sensorTypes", new TreeMap<>(IotSimulatorService.sensorTypes()));
        model.addAttribute("batchSize", DeviceService.BATCH_SIZE);
        return "owner/devices";
    }

    @PostMapping
    public String create(@AuthenticationPrincipal AppUserDetails principal, @RequestParam String name,
                         @RequestParam String sensorType, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            DeviceService.CreatedDevice created = devices.register(me, name, sensorType);
            redirect.addFlashAttribute("flashSuccess", "Device '" + created.device().getName() + "' was registered.");
            redirect.addFlashAttribute("newKey", created.apiKey());
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/owner/devices";
    }

    /** Receives one reading from a device that is connected to the owner's browser (Bluetooth or USB). */
    @PostMapping("/{id}/live")
    @ResponseBody
    public Map<String, Object> live(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                                    @RequestParam double value, @RequestParam(required = false) String unit) {
        User me = users.requireActive(principal.getId());
        Device device = devices.getOwned(id, me);
        int buffered = devices.ingestLive(device, value, unit);
        return Map.<String, Object>of(
                "status", buffered == 0 ? "stored-encrypted" : "buffered",
                "buffered", buffered,
                "batchSize", DeviceService.BATCH_SIZE,
                "readings", device.getReadingsCount());
    }

    @PostMapping("/{id}/flush")
    public String flush(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                        RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            devices.flush(devices.getOwned(id, me));
            redirect.addFlashAttribute("flashSuccess", "The buffered readings were encrypted and stored as a new file.");
        } catch (IllegalStateException | IllegalArgumentException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/owner/devices";
    }

    @PostMapping("/{id}/delete")
    public String delete(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                         RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        devices.delete(devices.getOwned(id, me));
        redirect.addFlashAttribute("flashSuccess", "The device and its API key were deleted. Stored files are kept.");
        return "redirect:/owner/devices";
    }
}