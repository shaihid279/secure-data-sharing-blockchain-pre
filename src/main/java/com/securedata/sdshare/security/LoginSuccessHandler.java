package com.securedata.sdshare.security;

import com.securedata.sdshare.model.User;
import com.securedata.sdshare.service.LoginAttemptService;
import com.securedata.sdshare.service.SecurityAlertService;
import com.securedata.sdshare.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.math.BigInteger;

/**
 * After a successful login the user's PRE secret key is unlocked with the password that was just
 * typed and kept in the server-side session only. Nothing usable is ever stored in the database.
 * The sign-in (with its IP address) is also written to the security log.
 */
@Component
public class LoginSuccessHandler implements AuthenticationSuccessHandler {

    private final UserService userService;
    private final LoginAttemptService attempts;
    private final SecurityAlertService alerts;

    public LoginSuccessHandler(UserService userService, LoginAttemptService attempts, SecurityAlertService alerts) {
        this.userService = userService;
        this.attempts = attempts;
        this.alerts = alerts;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        AppUserDetails principal = (AppUserDetails) authentication.getPrincipal();
        BigInteger secret = userService.unwrapSecret(principal.getId(), request.getParameter("password"));
        request.getSession().setAttribute(SessionKeys.PRE_SECRET, secret);
        attempts.reset(principal.getId());
        User user = userService.get(principal.getId());
        alerts.recordSuccessfulLogin(request, user);
        response.sendRedirect(request.getContextPath() + "/dashboard");
    }
}