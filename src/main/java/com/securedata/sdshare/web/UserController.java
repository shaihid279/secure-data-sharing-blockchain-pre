package com.securedata.sdshare.web;

import com.securedata.sdshare.model.ChainTransaction;
import com.securedata.sdshare.model.RequestStatus;
import com.securedata.sdshare.model.StoredFile;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.AccessGrantRepository;
import com.securedata.sdshare.repository.AccessRequestRepository;
import com.securedata.sdshare.repository.ChainTransactionRepository;
import com.securedata.sdshare.repository.StoredFileRepository;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.AccessService;
import com.securedata.sdshare.service.AnalyticsService;
import com.securedata.sdshare.service.FileService;
import com.securedata.sdshare.service.UserService;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Controller
@RequestMapping("/user")
public class UserController {

    /** One row of the file catalog: the file plus this user's access state (GRANTED, PENDING or NONE). */
    public record CatalogItem(StoredFile file, String status) {
    }

    private final UserService users;
    private final FileService files;
    private final AccessService access;
    private final StoredFileRepository fileRepo;
    private final AccessGrantRepository grantRepo;
    private final AccessRequestRepository requestRepo;
    private final ChainTransactionRepository txRepo;
    private final AnalyticsService analytics;

    public UserController(UserService users, FileService files, AccessService access, StoredFileRepository fileRepo,
                          AccessGrantRepository grantRepo, AccessRequestRepository requestRepo,
                          ChainTransactionRepository txRepo, AnalyticsService analytics) {
        this.users = users;
        this.files = files;
        this.access = access;
        this.fileRepo = fileRepo;
        this.grantRepo = grantRepo;
        this.requestRepo = requestRepo;
        this.txRepo = txRepo;
        this.analytics = analytics;
    }

    @GetMapping("/dashboard")
    public String dashboard(@AuthenticationPrincipal AppUserDetails principal, Model model) {
        User me = users.requireActive(principal.getId());
        model.addAttribute("availableCount", fileRepo.count());
        model.addAttribute("grantedCount", grantRepo.countByRecipientAndActiveTrue(me));
        model.addAttribute("pendingCount", requestRepo.countByRequesterAndStatus(me, RequestStatus.PENDING));
        List<ChainTransaction> relevant = txRepo.findRelevantTo(me.getEmail(), me.getId(), PageRequest.of(0, 200));
        model.addAttribute("recent", relevant.stream().limit(8).toList());
        model.addAttribute("activity", analytics.eventsPerDay(relevant, 7));
        return "user/dashboard";
    }

    @GetMapping("/catalog")
    public String catalog(@AuthenticationPrincipal AppUserDetails principal,
                          @org.springframework.web.bind.annotation.RequestParam(required = false) String q, Model model) {
        User me = users.requireActive(principal.getId());
        Set<Long> granted = access.activeGrantsFor(me).stream()
                .map(g -> g.getFile().getId()).collect(Collectors.toSet());
        Set<Long> pending = access.pendingBy(me).stream()
                .map(r -> r.getFile().getId()).collect(Collectors.toSet());
        List<CatalogItem> items = new ArrayList<>();
        String needle = q == null ? "" : q.trim().toLowerCase();
        model.addAttribute("q", q == null ? "" : q.trim());
        for (StoredFile f : files.all()) {
            if (!needle.isEmpty() && !f.getOriginalName().toLowerCase().contains(needle)
                    && !f.getCategory().toLowerCase().contains(needle)
                    && !f.getOwner().getFullName().toLowerCase().contains(needle)) {
                continue;
            }
            String status = granted.contains(f.getId()) ? "GRANTED" : pending.contains(f.getId()) ? "PENDING" : "NONE";
            items.add(new CatalogItem(f, status));
        }
        model.addAttribute("items", items);
        return "user/catalog";
    }

    @PostMapping("/files/{id}/request")
    public String requestAccess(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                                RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            access.requestAccess(me, id);
            redirect.addFlashAttribute("flashSuccess", "Your access request was sent to the Data Owner and recorded on the blockchain.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/user/catalog";
    }

    @GetMapping("/shared")
    public String shared(@AuthenticationPrincipal AppUserDetails principal, Model model) {
        User me = users.requireActive(principal.getId());
        model.addAttribute("grants", access.activeGrantsFor(me));
        return "user/shared";
    }
}