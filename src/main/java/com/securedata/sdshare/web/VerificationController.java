package com.securedata.sdshare.web;

import com.securedata.sdshare.model.OrganizationType;
import com.securedata.sdshare.model.RequestStatus;
import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.model.VerificationRequest;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.UserService;
import com.securedata.sdshare.service.VerificationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.List;

/** The blue tick page of a Data Owner or Authorized User. */
@Controller
@RequestMapping("/verification")
public class VerificationController {

    private final UserService users;
    private final VerificationService verification;

    public VerificationController(UserService users, VerificationService verification) {
        this.users = users;
        this.verification = verification;
    }

    @GetMapping
    public String view(@AuthenticationPrincipal AppUserDetails principal, Model model) {
        User me = users.requireActive(principal.getId());
        if (me.getRole() == Role.ADMIN) {
            return "redirect:/admin/verification";
        }
        VerificationRequest latest = verification.latestFor(me);
        boolean pending = latest != null && latest.getStatus() == RequestStatus.PENDING;
        model.addAttribute("account", me);
        model.addAttribute("latest", latest);
        model.addAttribute("pending", pending);
        model.addAttribute("canSubmit", !me.isVerified() && !pending);
        model.addAttribute("types", OrganizationType.values());
        model.addAttribute("maxDocuments", VerificationService.MAX_DOCUMENTS);
        return "verification";
    }

    @PostMapping
    public String submit(@AuthenticationPrincipal AppUserDetails principal,
                         @RequestParam String organizationType,
                         @RequestParam String organization,
                         @RequestParam String designation,
                         @RequestParam(required = false) String note,
                         @RequestParam(value = "documents", required = false) List<MultipartFile> documents,
                         RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            List<VerificationService.Upload> uploads = new ArrayList<>();
            if (documents != null) {
                for (MultipartFile file : documents) {
                    if (!file.isEmpty()) {
                        uploads.add(new VerificationService.Upload(file.getOriginalFilename(), file.getSize(),
                                file::getInputStream));
                    }
                }
            }
            verification.submit(me, organizationType, organization, designation, note, uploads);
            redirect.addFlashAttribute("flashSuccess", "Your documents were encrypted and sent to the administrator. "
                    + "You will get a notification when the review is finished.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/verification";
    }
}