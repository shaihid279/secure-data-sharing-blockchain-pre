package com.securedata.sdshare.service;

import com.securedata.sdshare.model.AlertType;
import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.SecurityAlert;
import com.securedata.sdshare.model.Severity;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.SecurityAlertRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Records security-relevant events together with the source IP address and browser, so that users and
 * administrators can see who is trying to reach their account or data.
 */
@Service
public class SecurityAlertService {

    public record IpSummary(String ip, long events, LocalDateTime lastSeen, String lastEvent) {
    }

    private final SecurityAlertRepository alerts;
    private final NotificationService notifications;

    public SecurityAlertService(SecurityAlertRepository alerts, NotificationService notifications) {
        this.alerts = alerts;
        this.notifications = notifications;
    }

    /**
     * Saves an alert in its own transaction, so it survives even when the calling business transaction rolls back.
     * Pass null as the request to use the request that is currently being processed.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(HttpServletRequest request, AlertType type, Severity severity, String subjectEmail,
                       Long ownerUserId, String details) {
        alerts.save(build(request, type, severity, subjectEmail, ownerUserId, details));
    }

    /** Stores the sign-in and raises a warning when a known user signs in from an IP address not seen before. */
    public void recordSuccessfulLogin(HttpServletRequest request, User user) {
        String ip = clientIp(request);
        long previousLogins = alerts.countByOwnerUserIdAndType(user.getId(), AlertType.LOGIN_SUCCESS);
        boolean knownIp = alerts.existsByOwnerUserIdAndTypeAndIpAddress(user.getId(), AlertType.LOGIN_SUCCESS, ip);
        alerts.save(build(request, AlertType.LOGIN_SUCCESS, Severity.INFO, user.getEmail(), user.getId(),
                "Signed in successfully"));
        if (previousLogins > 0 && !knownIp) {
            alerts.save(build(request, AlertType.NEW_IP_LOGIN, Severity.WARNING, user.getEmail(), user.getId(),
                    "Signed in from a new IP address: " + ip));
            notifications.notify(user, "New sign-in from IP address " + ip
                    + ". If this was not you, change your password immediately.", "/security");
        }
    }

    /** Newest alerts first. Administrators see everything, other users only alerts about their own account and data. */
    public List<SecurityAlert> latest(User viewer, Severity filter, int limit) {
        PageRequest page = PageRequest.of(0, limit);
        List<SecurityAlert> list = viewer.getRole() == Role.ADMIN
                ? alerts.findAllByOrderByIdDesc(page)
                : alerts.findByOwnerUserIdOrderByIdDesc(viewer.getId(), page);
        return filter == null ? list : list.stream().filter(a -> a.getSeverity() == filter).toList();
    }

    public long countSince(User viewer, Duration window, Severity... severities) {
        LocalDateTime since = LocalDateTime.now().minus(window);
        List<Severity> list = List.of(severities);
        return viewer.getRole() == Role.ADMIN
                ? alerts.countByCreatedAtAfterAndSeverityIn(since, list)
                : alerts.countByOwnerUserIdAndCreatedAtAfterAndSeverityIn(viewer.getId(), since, list);
    }

    /** The IP addresses behind most warnings and critical events. */
    public List<IpSummary> topIps(List<SecurityAlert> list) {
        Map<String, List<SecurityAlert>> byIp = list.stream()
                .filter(a -> a.getSeverity() != Severity.INFO && a.getIpAddress() != null)
                .collect(Collectors.groupingBy(SecurityAlert::getIpAddress));
        return byIp.entrySet().stream()
                .map(entry -> {
                    SecurityAlert last = entry.getValue().stream()
                            .max(Comparator.comparing(SecurityAlert::getCreatedAt)).orElseThrow();
                    return new IpSummary(entry.getKey(), entry.getValue().size(), last.getCreatedAt(),
                            last.getType().getLabel());
                })
                .sorted((a, b) -> Long.compare(b.events(), a.events()))
                .limit(8)
                .toList();
    }

    private SecurityAlert build(HttpServletRequest request, AlertType type, Severity severity, String subjectEmail,
                                Long ownerUserId, String details) {
        HttpServletRequest source = request != null ? request : currentRequest();
        SecurityAlert alert = new SecurityAlert();
        alert.setType(type);
        alert.setSeverity(severity);
        alert.setSubjectEmail(truncate(subjectEmail, 150));
        alert.setOwnerUserId(ownerUserId);
        alert.setDetails(truncate(details, 400));
        if (source == null) {
            alert.setIpAddress("internal");
            alert.setDevice("Server");
        } else {
            String agent = source.getHeader("User-Agent");
            alert.setIpAddress(clientIp(source));
            alert.setUserAgent(truncate(agent, 255));
            alert.setDevice(describeAgent(agent));
        }
        return alert;
    }

    private static HttpServletRequest currentRequest() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        return attributes instanceof ServletRequestAttributes servlet ? servlet.getRequest() : null;
    }

    /**
     * The address of the TCP connection. The X-Forwarded-For header is deliberately not used,
     * because anybody can forge it and hide their real address.
     */
    static String clientIp(HttpServletRequest request) {
        String address = request.getRemoteAddr();
        if ("0:0:0:0:0:0:0:1".equals(address) || "::1".equals(address)) {
            return "127.0.0.1 (localhost)";
        }
        return address;
    }

    static String describeAgent(String agent) {
        if (agent == null || agent.isBlank()) {
            return "Unknown device";
        }
        String l = agent.toLowerCase();
        String browser = l.contains("edg/") ? "Edge"
                : l.contains("opr/") || l.contains("opera") ? "Opera"
                : l.contains("chrome") ? "Chrome"
                : l.contains("firefox") ? "Firefox"
                : l.contains("safari") ? "Safari"
                : l.contains("curl") ? "curl"
                : l.contains("postman") ? "Postman"
                : l.contains("python") ? "Python script"
                : "Unknown client";
        String os = l.contains("windows") ? "Windows"
                : l.contains("android") ? "Android"
                : l.contains("iphone") || l.contains("ipad") ? "iOS"
                : l.contains("mac os") ? "macOS"
                : l.contains("linux") ? "Linux"
                : "";
        return os.isEmpty() ? browser : browser + " on " + os;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}