package com.securedata.sdshare.web;

import com.securedata.sdshare.model.User;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.ProfileService;
import com.securedata.sdshare.service.UserService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;

@Controller
@RequestMapping("/profile")
public class ProfileController {

    private final UserService users;
    private final ProfileService profile;

    public ProfileController(UserService users, ProfileService profile) {
        this.users = users;
        this.profile = profile;
    }

    @GetMapping
    public String view(@AuthenticationPrincipal AppUserDetails principal, Model model) {
        User me = users.requireActive(principal.getId());
        model.addAttribute("account", me);
        model.addAttribute("hasPhoto", profile.hasPhoto(me.getId()));
        return "profile";
    }

    @PostMapping("/details")
    public String details(@AuthenticationPrincipal AppUserDetails principal, @RequestParam String fullName,
                          @RequestParam(required = false) String organization, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            profile.updateDetails(me, fullName, organization);
            redirect.addFlashAttribute("flashSuccess", "Your profile was updated.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/profile";
    }

    @PostMapping("/photo")
    public String uploadPhoto(@AuthenticationPrincipal AppUserDetails principal,
                              @RequestParam("photo") MultipartFile photo, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            profile.savePhoto(me.getId(), photo.getBytes());
            redirect.addFlashAttribute("flashSuccess", "Your profile photo was updated.");
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/profile";
    }

    @PostMapping("/photo/delete")
    public String deletePhoto(@AuthenticationPrincipal AppUserDetails principal, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        profile.deletePhoto(me.getId());
        redirect.addFlashAttribute("flashSuccess", "Your profile photo was removed.");
        return "redirect:/profile";
    }

    @PostMapping("/password")
    public String changePassword(@AuthenticationPrincipal AppUserDetails principal,
                                 @RequestParam String currentPassword, @RequestParam String newPassword,
                                 @RequestParam String confirmPassword, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            if (!newPassword.equals(confirmPassword)) {
                throw new IllegalArgumentException("The new passwords do not match.");
            }
            profile.changePassword(me, currentPassword, newPassword);
            redirect.addFlashAttribute("flashSuccess", "Your password was changed. Your private key is now protected by the new password.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/profile";
    }

    /** Avatar of any user, shown next to names. Requires a signed-in session. */
    @GetMapping("/photo/{id}")
    public ResponseEntity<byte[]> photo(@PathVariable Long id) {
        return profile.photoOf(id)
                .map(bytes -> ResponseEntity.ok()
                        .cacheControl(CacheControl.noCache())
                        .contentType(MediaType.IMAGE_PNG)
                        .header("X-Content-Type-Options", "nosniff")
                        .body(bytes))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}