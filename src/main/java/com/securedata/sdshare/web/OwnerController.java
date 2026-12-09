package com.securedata.sdshare.web;

import com.securedata.sdshare.model.*;
import com.securedata.sdshare.repository.AccessGrantRepository;
import com.securedata.sdshare.repository.AccessRequestRepository;
import com.securedata.sdshare.repository.ChainTransactionRepository;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.security.SessionKeys;
import com.securedata.sdshare.service.*;
import jakarta.servlet.http.HttpSession;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

@Controller
@RequestMapping("/owner")
public class OwnerController {

    private final UserService users;
    private final FileService files;
    private final AccessService access;
    private final IotSimulatorService simulator;
    private final AccessGrantRepository grantRepo;
    private final AccessRequestRepository requestRepo;
    private final ChainTransactionRepository txRepo;
    private final AnalyticsService analytics;

    public OwnerController(UserService users, FileService files, AccessService access, IotSimulatorService simulator,
                           AccessGrantRepository grantRepo, AccessRequestRepository requestRepo,
                           ChainTransactionRepository txRepo, AnalyticsService analytics) {
        this.users = users;
        this.files = files;
        this.access = access;
        this.simulator = simulator;
        this.grantRepo = grantRepo;
        this.requestRepo = requestRepo;
        this.txRepo = txRepo;
        this.analytics = analytics;
    }

    @GetMapping("/dashboard")
    public String dashboard(@AuthenticationPrincipal AppUserDetails principal, Model model) {
        User me = users.requireActive(principal.getId());
        List<StoredFile> mine = files.ownedBy(me);
        model.addAttribute("fileCount", mine.size());
        model.addAttribute("storageBytes", mine.stream().mapToLong(StoredFile::getSizeBytes).sum());
        model.addAttribute("activeShares", grantRepo.countByFileOwnerAndActiveTrue(me));
        model.addAttribute("pendingCount", requestRepo.countByFileOwnerAndStatus(me, RequestStatus.PENDING));
        List<ChainTransaction> relevant = txRepo.findRelevantTo(me.getEmail(), me.getId(), PageRequest.of(0, 200));
        model.addAttribute("recent", relevant.stream().limit(8).toList());
        model.addAttribute("activity", analytics.eventsPerDay(relevant, 7));
        model.addAttribute("categories", analytics.filesByCategory(mine));
        return "owner/dashboard";
    }

    @GetMapping("/files")
    public String fileList(@AuthenticationPrincipal AppUserDetails principal,
                           @RequestParam(required = false) String q,
                           @RequestParam(required = false) String section, Model model) {
        User me = users.requireActive(principal.getId());
        List<StoredFile> mine = files.ownedBy(me);
        String needle = q == null ? "" : q.trim().toLowerCase();
        DataCategory selected = DataCategory.parseOrNull(section);

        model.addAttribute("q", q == null ? "" : q.trim());
        model.addAttribute("section", selected == null ? "" : selected.name());
        model.addAttribute("files", mine.stream()
                .filter(f -> selected == null || f.getCategoryEnum() == selected)
                .filter(f -> needle.isEmpty() || f.getOriginalName().toLowerCase().contains(needle)
                        || f.getCategoryLabel().toLowerCase().contains(needle)
                        || (f.getDescription() != null && f.getDescription().toLowerCase().contains(needle)))
                .toList());
        model.addAttribute("sections", files.sections(mine));
        model.addAttribute("totalFiles", mine.size());

        Map<DataCategory.Group, List<DataCategory>> groups = new LinkedHashMap<>();
        for (DataCategory category : DataCategory.values()) {
            groups.computeIfAbsent(category.getGroup(), g -> new ArrayList<>()).add(category);
        }
        model.addAttribute("groups", groups);
        model.addAttribute("sensorTypes", new TreeMap<>(IotSimulatorService.sensorTypes()));
        return "owner/files";
    }

    @PostMapping("/files/upload")
    public String upload(@AuthenticationPrincipal AppUserDetails principal,
                         @RequestParam("file") MultipartFile upload,
                         @RequestParam String category,
                         @RequestParam(required = false) String description,
                         RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            StoredFile saved = files.encryptAndStore(me, upload.getOriginalFilename(), upload::getInputStream,
                    upload.getSize(), category, description);
            redirect.addFlashAttribute("flashSuccess", "'" + saved.getOriginalName() + "' passed the content check for '"
                    + saved.getCategoryLabel() + "', was encrypted with AES-256-GCM and its hash was recorded on the blockchain.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/owner/files";
    }

    @PostMapping("/files/simulate")
    public String simulate(@AuthenticationPrincipal AppUserDetails principal,
                           @RequestParam String sensorType,
                           @RequestParam(defaultValue = "200") int rows,
                           RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            IotSimulatorService.SimulatedFile sim = simulator.generate(sensorType, rows);
            StoredFile saved = files.encryptAndStore(me, sim.name(), sim.data(), sim.category(),
                    "Simulated IoT readings (" + Math.max(10, Math.min(rows, 5000)) + " rows)");
            redirect.addFlashAttribute("flashSuccess", "Simulated IoT file '" + saved.getOriginalName()
                    + "' was generated and stored in '" + saved.getCategoryLabel()
                    + "', encrypted and recorded on the blockchain.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/owner/files";
    }

    @GetMapping("/files/{id}")
    public String fileDetail(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id, Model model) {
        User me = users.requireActive(principal.getId());
        StoredFile file = files.getOwned(id, me);
        model.addAttribute("file", file);
        model.addAttribute("grants", access.grantsOf(file));
        model.addAttribute("recipients", users.recipientsFor(me));
        model.addAttribute("events", txRepo.findByFileIdOrderByIdDesc(file.getId(), PageRequest.of(0, 10)));
        return "owner/file-detail";
    }

    @PostMapping("/files/{id}/share")
    public String share(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                        @RequestParam String email, @RequestParam(defaultValue = "0") int days,
                        HttpSession session, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            StoredFile file = files.getOwned(id, me);
            User recipient = users.findActiveRecipient(email);
            access.grant(me, file, recipient, SessionKeys.requireSecret(session), AccessService.expiryFromDays(days));
            redirect.addFlashAttribute("flashSuccess", "A re-encryption key was issued to " + recipient.getEmail() + ".");
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/owner/files/" + id;
    }

    @PostMapping("/grants/{grantId}/revoke")
    public String revoke(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long grantId,
                         RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        Long fileId = grantRepo.findById(grantId).map(g -> g.getFile().getId()).orElse(null);
        try {
            access.revoke(me, grantId);
            redirect.addFlashAttribute("flashSuccess", "Access revoked. The re-encryption key was deleted from the proxy.");
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return fileId == null ? "redirect:/owner/files" : "redirect:/owner/files/" + fileId;
    }

    @PostMapping("/files/{id}/delete")
    public String delete(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                         RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            access.deleteFile(me, id);
            redirect.addFlashAttribute("flashSuccess", "The file, its encrypted copy and all re-encryption keys were deleted.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/owner/files";
    }

    @GetMapping("/requests")
    public String requests(@AuthenticationPrincipal AppUserDetails principal, Model model) {
        User me = users.requireActive(principal.getId());
        model.addAttribute("requests", access.pendingFor(me));
        return "owner/requests";
    }

    @PostMapping("/requests/{id}/approve")
    public String approve(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                          @RequestParam(defaultValue = "0") int days,
                          HttpSession session, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            access.approve(me, id, SessionKeys.requireSecret(session), days);
            redirect.addFlashAttribute("flashSuccess", "Request approved and a re-encryption key was issued.");
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/owner/requests";
    }

    @PostMapping("/requests/{id}/reject")
    public String reject(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                         RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            access.reject(me, id);
            redirect.addFlashAttribute("flashSuccess", "Request rejected.");
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/owner/requests";
    }
}