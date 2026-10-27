package com.securedata.sdshare.web;

import com.securedata.sdshare.crypto.CryptoException;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.security.SessionKeys;
import com.securedata.sdshare.service.AccessService;
import com.securedata.sdshare.service.UserService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;

/** Single download endpoint. The service decides whether the caller is the owner or a delegated recipient. */
@Controller
public class FileDownloadController {

    private final UserService users;
    private final AccessService access;

    public FileDownloadController(UserService users, AccessService access) {
        this.users = users;
        this.access = access;
    }

    @GetMapping("/files/{id}/download")
    public ResponseEntity<byte[]> download(@AuthenticationPrincipal AppUserDetails principal,
                                           @PathVariable Long id, HttpSession session) {
        User me = users.requireActive(principal.getId());
        try {
            AccessService.Download result = access.download(me, id, SessionKeys.requireSecret(session));
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            ContentDisposition.attachment().filename(result.fileName(), StandardCharsets.UTF_8).build().toString())
                    .header("X-Content-Type-Options", "nosniff")
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .contentLength(result.data().length)
                    .body(result.data());
        } catch (AccessDeniedException e) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, e.getMessage());
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        } catch (CryptoException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "The file could not be decrypted with your key. Ask the Data Owner to share it again.");
        }
    }
}