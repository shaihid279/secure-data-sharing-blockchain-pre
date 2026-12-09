package com.securedata.sdshare.security;

import com.securedata.sdshare.model.AlertType;
import com.securedata.sdshare.model.Severity;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.UserRepository;
import com.securedata.sdshare.service.SecurityAlertService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** Every rejected sign-in becomes a security alert that shows the source IP address and browser. */
@Component
public class LoginFailureHandler implements AuthenticationFailureHandler {

    private final UserRepository users;
    private final SecurityAlertService alerts;

    public LoginFailureHandler(UserRepository users, SecurityAlertService alerts) {
        this.users = users;
        this.alerts = alerts;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        String typed = request.getParameter("username");
        String email = typed == null ? "" : typed.trim();
        if (email.length() > 150) {
            email = email.substring(0, 150);
        }
        User user = email.isEmpty() ? null : users.findByEmailIgnoreCase(email).orElse(null);

        String reason;
        AlertType type;
        String details;
        if (exception instanceof LockedException) {
            reason = "locked";
            type = AlertType.LOGIN_LOCKED_ATTEMPT;
            details = "Sign-in attempt while the account is locked";
        } else if (exception instanceof DisabledException) {
            reason = "disabled";
            type = AlertType.LOGIN_DISABLED_ATTEMPT;
            details = "Sign-in attempt on a disabled account";
        } else if (user == null) {
            reason = "error";
            type = AlertType.LOGIN_UNKNOWN_ACCOUNT;
            details = "Sign-in attempt with an e-mail address that has no account";
        } else {
            reason = "error";
            type = AlertType.LOGIN_FAILED;
            details = "Sign-in attempt with a wrong password";
        }
        alerts.record(request, type, Severity.WARNING, email, user == null ? null : user.getId(), details);
        response.sendRedirect(request.getContextPath() + "/login?" + reason);
    }
}