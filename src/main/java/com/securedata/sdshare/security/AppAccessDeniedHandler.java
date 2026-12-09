package com.securedata.sdshare.security;

import com.securedata.sdshare.model.AlertType;
import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.Severity;
import com.securedata.sdshare.service.SecurityAlertService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Logs attempts to open pages the user is not allowed to see. When a normal user simply opens a page of the
 * other mode (for example an owner page while in Authorized User mode) he is sent to his dashboard instead.
 */
@Component
public class AppAccessDeniedHandler implements AccessDeniedHandler {

    private final SecurityAlertService alerts;
    private final AccessDeniedHandlerImpl fallback = new AccessDeniedHandlerImpl();

    public AppAccessDeniedHandler(SecurityAlertService alerts) {
        this.alerts = alerts;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException exception) throws IOException, ServletException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        AppUserDetails user = authentication != null && authentication.getPrincipal() instanceof AppUserDetails d ? d : null;
        String path = request.getRequestURI();
        String context = request.getContextPath();
        boolean csrf = exception instanceof CsrfException;

        boolean otherMode = user != null && user.getRole() != Role.ADMIN
                && (path.startsWith(context + "/owner/") || path.startsWith(context + "/user/"));
        if (otherMode && !csrf) {
            response.sendRedirect(context + "/dashboard");
            return;
        }
        String details = csrf
                ? "Request rejected: missing or invalid CSRF token for " + path
                : "Tried to open " + path + " without permission";
        alerts.record(request, AlertType.FORBIDDEN_PAGE, Severity.WARNING,
                user == null ? null : user.getUsername(), user == null ? null : user.getId(), details);
        fallback.handle(request, response, exception);
    }
}