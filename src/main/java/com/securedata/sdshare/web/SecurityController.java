package com.securedata.sdshare.web;

import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.SecurityAlert;
import com.securedata.sdshare.model.Severity;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.SecurityAlertService;
import com.securedata.sdshare.service.UserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Duration;
import java.util.List;

@Controller
public class SecurityController {

    private final UserService users;
    private final SecurityAlertService alertService;

    public SecurityController(UserService users, SecurityAlertService alertService) {
        this.users = users;
        this.alertService = alertService;
    }

    @GetMapping("/security")
    public String view(@AuthenticationPrincipal AppUserDetails principal,
                       @RequestParam(required = false) String severity, Model model) {
        User me = users.requireActive(principal.getId());
        Severity filter = parse(severity);
        List<SecurityAlert> everything = alertService.latest(me, null, 200);
        List<SecurityAlert> shown = filter == null ? everything.stream().limit(100).toList()
                : everything.stream().filter(a -> a.getSeverity() == filter).limit(100).toList();

        model.addAttribute("alerts", shown);
        model.addAttribute("topIps", alertService.topIps(everything));
        model.addAttribute("warnings", alertService.countSince(me, Duration.ofHours(24), Severity.WARNING));
        model.addAttribute("criticals", alertService.countSince(me, Duration.ofHours(24), Severity.CRITICAL));
        model.addAttribute("severity", filter == null ? "" : filter.name());
        model.addAttribute("admin", me.getRole() == Role.ADMIN);
        return "security";
    }

    private static Severity parse(String value) {
        try {
            return value == null || value.isBlank() ? null : Severity.valueOf(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}