package com.securedata.sdshare.web;

import com.securedata.sdshare.crypto.CryptoException;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.model.VerificationDocument;
import com.securedata.sdshare.model.VerificationRequest;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.security.SessionKeys;
import com.securedata.sdshare.service.UserService;
import com.securedata.sdshare.service.VerificationService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** The administrator reviews the submitted documents and grants or refuses the blue tick. */
@Controller
@RequestMapping("/admin/verification")
public class AdminVerificationController {

    private final UserService users;
    private final VerificationService verification;

    public AdminVerificationController(UserService users, VerificationService verification) {
        this.users = users;
        this.verification = verification;
    }

    @GetMapping
    public String overview(Model model) {
        model.addAttribute("pending", verification.pending());
        model.addAttribute("verified", verification.verifiedUsers());
        model.addAttribute("decisions", verification.recentDecisions());
        return "admin/verification";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model) {
        VerificationRequest vr = verification.get(id);
        model.addAttribute("vr", vr);
        model.addAttribute("documents", verification.documentsOf(vr));
        return "admin/verification-detail";
    }

    @PostMapping("/{id}/approve")
    public String approve(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                          @RequestParam(required = false) String note, RedirectAttributes redirect) {
        User admin = users.requireActive(principal.getId());
        try {
            verification.approve(admin, id, note);
            redirect.addFlashAttribute("flashSuccess", "The user is now verified and has a blue tick.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/admin/verification";
    }

    @PostMapping("/{id}/reject")
    public String reject(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                         @RequestParam String reason, RedirectAttributes redirect) {
        User admin = users.requireActive(principal.getId());
        try {
            verification.reject(admin, id, reason);
            redirect.addFlashAttribute("flashSuccess", "The request was rejected and the user was notified.");
            return "redirect:/admin/verification";
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
            return "redirect:/admin/verification/" + id;
        }
    }

    @PostMapping("/users/{userId}/remove-tick")
    public String removeTick(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long userId,
                             @RequestParam String reason, RedirectAttributes redirect) {
        User admin = users.requireActive(principal.getId());
        try {
            verification.removeTick(admin, userId, reason);
            redirect.addFlashAttribute("flashSuccess", "The blue tick was removed.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/admin/verification";
    }

    /** Decrypts a submitted document with the administrator's private key and sends it. */
    @GetMapping("/documents/{docId}")
    public void document(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long docId,
                         @RequestParam(defaultValue = "false") boolean inline, HttpSession session,
                         HttpServletResponse response) throws IOException {
        User admin = users.requireActive(principal.getId());
        VerificationDocument doc = verification.document(docId);
        byte[] key;
        try {
            key = verification.documentKey(admin, doc, SessionKeys.requireSecret(session));
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        } catch (CryptoException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "The document could not be decrypted with your key.");
        }
        boolean showInline = inline && doc.isImage();
        response.setContentType(showInline
                ? ("png".equals(doc.getExtension()) ? MediaType.IMAGE_PNG_VALUE : MediaType.IMAGE_JPEG_VALUE)
                : MediaType.APPLICATION_OCTET_STREAM_VALUE);
        ContentDisposition disposition = showInline
                ? ContentDisposition.inline().filename(doc.getOriginalName(), StandardCharsets.UTF_8).build()
                : ContentDisposition.attachment().filename(doc.getOriginalName(), StandardCharsets.UTF_8).build();
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, disposition.toString());
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        response.setContentLengthLong(doc.getSizeBytes());
        verification.writeDocument(doc, key, response.getOutputStream());
    }
}