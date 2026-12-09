package com.securedata.sdshare.web;

import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * One click switches the signed-in account between Data Owner mode and Authorized User mode.
 * The session (and the unlocked private key in it) stays the same; only the active mode changes.
 */
@Controller
public class SwitchModeController {

    private final UserService users;
    private final SecurityContextRepository contextRepository;

    public SwitchModeController(UserService users, SecurityContextRepository contextRepository) {
        this.users = users;
        this.contextRepository = contextRepository;
    }

    @PostMapping("/switch-mode")
    public String switchMode(@AuthenticationPrincipal AppUserDetails principal, @RequestParam String target,
                             HttpServletRequest request, HttpServletResponse response, RedirectAttributes redirect) {
        User user = users.requireActive(principal.getId());
        if (user.getRole() == Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrators cannot switch modes.");
        }
        Role mode;
        String destination;
        switch (target) {
            case "owner" -> {
                mode = Role.DATA_OWNER;
                destination = "redirect:/owner/dashboard";
            }
            case "user" -> {
                mode = Role.AUTHORIZED_USER;
                destination = "redirect:/user/dashboard";
            }
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown mode.");
        }
        AppUserDetails updated = new AppUserDetails(user, mode);
        UsernamePasswordAuthenticationToken token =
                UsernamePasswordAuthenticationToken.authenticated(updated, null, updated.getAuthorities());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(token);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
        redirect.addFlashAttribute("flashSuccess", "You are now in " + mode.getLabel() + " mode.");
        return destination;
    }
}