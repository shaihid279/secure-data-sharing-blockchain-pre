package com.securedata.sdshare.web;

import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.repository.UserRepository;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.NotificationService;
import com.securedata.sdshare.service.TransferService;
import com.securedata.sdshare.service.VerificationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Adds the fresh signed-in user, the unread-notification count, the open verification requests (administrators)
 * and the open company transfers (company heads) to every page model.
 */
@ControllerAdvice
public class GlobalModelAdvice {

    private final UserRepository users;
    private final NotificationService notifications;
    private final VerificationService verification;
    private final TransferService transfers;

    public GlobalModelAdvice(UserRepository users, NotificationService notifications,
                             VerificationService verification, TransferService transfers) {
        this.users = users;
        this.notifications = notifications;
        this.verification = verification;
        this.transfers = transfers;
    }

    @ModelAttribute
    public void addCommon(@AuthenticationPrincipal AppUserDetails principal, Model model) {
        if (principal == null) {
            return;
        }
        users.findById(principal.getId()).ifPresent(user -> {
            model.addAttribute("navUser", user);
            model.addAttribute("unreadCount", notifications.unreadCount(user.getId()));
            if (user.getRole() == Role.ADMIN) {
                model.addAttribute("pendingVerifications", verification.pendingCount());
            }
            if (user.isCompanyHead()) {
                model.addAttribute("transferAlerts", transfers.alertCount(user));
            }
        });
    }
}