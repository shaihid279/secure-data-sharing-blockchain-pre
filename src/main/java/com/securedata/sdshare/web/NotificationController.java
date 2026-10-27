package com.securedata.sdshare.web;

import com.securedata.sdshare.model.User;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.NotificationService;
import com.securedata.sdshare.service.UserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class NotificationController {

    private final UserService users;
    private final NotificationService notifications;

    public NotificationController(UserService users, NotificationService notifications) {
        this.users = users;
        this.notifications = notifications;
    }

    /** Shows the latest notifications (unread ones are highlighted) and then marks them all as read. */
    @GetMapping("/notifications")
    public String list(@AuthenticationPrincipal AppUserDetails principal, Model model) {
        User me = users.requireActive(principal.getId());
        model.addAttribute("items", notifications.latest(me));
        notifications.markAllRead(me);
        return "notifications";
    }
}