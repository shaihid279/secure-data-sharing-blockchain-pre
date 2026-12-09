package com.securedata.sdshare.web;

import com.securedata.sdshare.model.User;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.RequesterBlockService;
import com.securedata.sdshare.service.UserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/owner/blocked")
public class BlockedUsersController {

    private final UserService users;
    private final RequesterBlockService blocks;

    public BlockedUsersController(UserService users, RequesterBlockService blocks) {
        this.users = users;
        this.blocks = blocks;
    }

    @GetMapping
    public String list(@AuthenticationPrincipal AppUserDetails principal, Model model) {
        User me = users.requireActive(principal.getId());
        model.addAttribute("blocked", blocks.blockedBy(me));
        return "owner/blocked";
    }

    @PostMapping("/{userId}/unblock")
    public String unblock(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long userId,
                          RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            blocks.unblock(me, userId);
            redirect.addFlashAttribute("flashSuccess", "The user was unblocked and can request your data again.");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/owner/blocked";
    }
}