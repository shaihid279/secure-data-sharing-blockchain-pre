package com.securedata.sdshare.web;

import com.securedata.sdshare.repository.UserRepository;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.NotificationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Adds the fresh signed-in user and the unread-notification count to every page model. */
@ControllerAdvice
public class GlobalModelAdvice {

    private final UserRepository users;
    private final NotificationService notifications;

    public GlobalModelAdvice(UserRepository users, NotificationService notifications) {
        this.users = users;
        this.notifications = notifications;
    }

    @ModelAttribute
    public void addCommon(@AuthenticationPrincipal AppUserDetails principal, Model model) {
        if (principal == null) {
            return;
        }
        users.findById(principal.getId()).ifPresent(user -> {
            model.addAttribute("navUser", user);
            model.addAttribute("unreadCount", notifications.unreadCount(user.getId()));
        });
    }
}