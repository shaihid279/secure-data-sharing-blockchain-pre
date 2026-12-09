package com.securedata.sdshare.web;

import com.securedata.sdshare.crypto.CryptoException;
import com.securedata.sdshare.model.StoredFile;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.security.SessionKeys;
import com.securedata.sdshare.service.AccessService;
import com.securedata.sdshare.service.FileService;
import com.securedata.sdshare.service.UserService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Download, in-browser playback and preview of files. The service decides whether the caller is the owner or a
 * delegated recipient. Files are decrypted while they are sent, so the plaintext is never written to the server disk.
 */
@Controller
public class FileDownloadController {

    private static final Pattern RANGE = Pattern.compile("bytes=(\\d*)-(\\d*)");

    private final UserService users;
    private final AccessService access;
    private final FileService files;

    public FileDownloadController(UserService users, AccessService access, FileService files) {
        this.users = users;
        this.access = access;
        this.files = files;
    }

    /** Full download as an attachment. */
    @GetMapping("/files/{id}/download")
    public void download(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                         HttpSession session, HttpServletResponse response) throws IOException {
        User me = users.requireActive(principal.getId());
        AccessService.Authorized authorized = authorize(me, id, session);
        StoredFile file = authorized.file();

        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(file.getOriginalName(), StandardCharsets.UTF_8).build().toString());
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        response.setContentLengthLong(file.getSizeBytes());
        files.decryptTo(file, authorized.fileKey(), 0, file.getSizeBytes() - 1, response.getOutputStream());
        access.recordDownload(me, file, "Decrypted download");
    }

    /** Preview page with a video player or an image. */
    @GetMapping("/files/{id}/view")
    public String view(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                       HttpSession session, Model model) {
        User me = users.requireActive(principal.getId());
        StoredFile file = authorize(me, id, session).file();
        if (!file.isStreamable()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This file type cannot be previewed. Use Download instead.");
        }
        model.addAttribute("file", file);
        model.addAttribute("video", file.isVideo());
        return "file-view";
    }

    /** Decrypted media stream with HTTP range support, so the player can seek without downloading everything. */
    @GetMapping("/files/{id}/stream")
    public void stream(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                       @RequestHeader(value = HttpHeaders.RANGE, required = false) String range,
                       HttpSession session, HttpServletResponse response) throws IOException {
        User me = users.requireActive(principal.getId());
        AccessService.Authorized authorized = authorize(me, id, session);
        StoredFile file = authorized.file();
        String contentType = contentTypeOf(file);
        if (contentType == null) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "This file type cannot be previewed. Use Download instead.");
        }

        long total = file.getSizeBytes();
        long start = 0;
        long end = total - 1;
        boolean partial = false;
        if (range != null) {
            try {
                Matcher matcher = RANGE.matcher(range.split(",")[0].trim());
                if (!matcher.matches() || (matcher.group(1).isEmpty() && matcher.group(2).isEmpty())) {
                    rejectRange(response, total);
                    return;
                }
                if (matcher.group(1).isEmpty()) {
                    start = Math.max(0, total - Long.parseLong(matcher.group(2)));
                } else {
                    start = Long.parseLong(matcher.group(1));
                    if (!matcher.group(2).isEmpty()) {
                        end = Math.min(end, Long.parseLong(matcher.group(2)));
                    }
                }
            } catch (NumberFormatException e) {
                rejectRange(response, total);
                return;
            }
            if (start > end || start >= total) {
                rejectRange(response, total);
                return;
            }
            partial = true;
        }

        response.setContentType(contentType);
        response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.inline().filename(file.getOriginalName(), StandardCharsets.UTF_8).build().toString());
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        if (partial) {
            response.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
            response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + total);
        }
        response.setContentLengthLong(end - start + 1);
        files.decryptTo(file, authorized.fileKey(), start, end, response.getOutputStream());
        if (start == 0) {
            access.recordDownload(me, file, "Playback");
        }
    }

    private AccessService.Authorized authorize(User me, Long id, HttpSession session) {
        try {
            AccessService.Authorized authorized = access.authorize(me, id, SessionKeys.requireSecret(session));
            files.verifyIntegrity(authorized.file());
            return authorized;
        } catch (AccessDeniedException e) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, e.getMessage());
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        } catch (CryptoException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "The file could not be decrypted with your key. Ask the Data Owner to share it again.");
        }
    }

    private static void rejectRange(HttpServletResponse response, long total) {
        response.setStatus(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
        response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + total);
    }

    private static String contentTypeOf(StoredFile file) {
        String name = file.getOriginalName().toLowerCase(Locale.ROOT);
        String extension = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        return switch (extension) {
            case "mp4" -> "video/mp4";
            case "m4v" -> "video/x-m4v";
            case "mov" -> "video/quicktime";
            case "webm" -> "video/webm";
            case "mkv" -> "video/x-matroska";
            case "avi" -> "video/x-msvideo";
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            default -> null;
        };
    }
}