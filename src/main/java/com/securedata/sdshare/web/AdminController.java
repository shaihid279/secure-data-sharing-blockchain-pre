package com.securedata.sdshare.web;

import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.AccessGrantRepository;
import com.securedata.sdshare.repository.BlockRepository;
import com.securedata.sdshare.repository.ChainTransactionRepository;
import com.securedata.sdshare.repository.StoredFileRepository;
import com.securedata.sdshare.repository.UserRepository;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.AnalyticsService;
import com.securedata.sdshare.service.BenchmarkService;
import com.securedata.sdshare.service.BlockchainService;
import com.securedata.sdshare.service.FileService;
import com.securedata.sdshare.service.UserService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Administrators manage accounts and monitor the system, but can never decrypt anybody's data. */
@Controller
@RequestMapping("/admin")
public class AdminController {

    private final UserService users;
    private final FileService files;
    private final BlockchainService chain;
    private final UserRepository userRepo;
    private final StoredFileRepository fileRepo;
    private final AccessGrantRepository grantRepo;
    private final BlockRepository blockRepo;
    private final ChainTransactionRepository txRepo;
    private final AnalyticsService analytics;
    private final BenchmarkService benchmark;

    public AdminController(UserService users, FileService files, BlockchainService chain, UserRepository userRepo,
                           StoredFileRepository fileRepo, AccessGrantRepository grantRepo,
                           BlockRepository blockRepo, ChainTransactionRepository txRepo,
                           AnalyticsService analytics, BenchmarkService benchmark) {
        this.users = users;
        this.files = files;
        this.chain = chain;
        this.userRepo = userRepo;
        this.fileRepo = fileRepo;
        this.grantRepo = grantRepo;
        this.blockRepo = blockRepo;
        this.txRepo = txRepo;
        this.analytics = analytics;
        this.benchmark = benchmark;
    }

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        model.addAttribute("ownerCount", userRepo.countByRole(Role.DATA_OWNER));
        model.addAttribute("userCount", userRepo.countByRole(Role.AUTHORIZED_USER));
        model.addAttribute("fileCount", fileRepo.count());
        model.addAttribute("storageBytes", fileRepo.totalSizeBytes());
        model.addAttribute("activeGrants", grantRepo.countByActiveTrue());
        model.addAttribute("blockCount", blockRepo.count());
        model.addAttribute("eventsDaily", analytics.systemEventsPerDay(7));
        model.addAttribute("eventsByType", analytics.eventsByType());
        model.addAttribute("usersByRole", analytics.usersByRole());
        model.addAttribute("filesByCategory", analytics.filesByCategory(fileRepo.findAll()));
        model.addAttribute("chainStatus", chain.verifyChain());
        return "admin/dashboard";
    }

    @GetMapping("/users")
    public String userList(Model model) {
        model.addAttribute("accounts", users.all());
        return "admin/users";
    }

    @PostMapping("/users/{id}/status")
    public String setStatus(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                            @org.springframework.web.bind.annotation.RequestParam boolean enabled,
                            RedirectAttributes redirect) {
        User admin = users.requireActive(principal.getId());
        try {
            users.setEnabled(id, enabled, admin);
            redirect.addFlashAttribute("flashSuccess", "Account " + (enabled ? "enabled." : "disabled."));
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/admin/users";
    }

    @GetMapping("/files")
    public String fileList(Model model) {
        model.addAttribute("files", files.all());
        return "admin/files";
    }

    @GetMapping("/benchmark")
    public String benchmarkPage() {
        return "admin/benchmark";
    }

    @PostMapping("/benchmark")
    public String runBenchmark(Model model) {
        model.addAttribute("report", benchmark.run());
        return "admin/benchmark";
    }

    @GetMapping("/blockchain")
    public String blockchain(Model model) {
        model.addAttribute("status", chain.verifyChain());
        model.addAttribute("blocks", chain.latestBlocks());
        return "admin/blockchain";
    }
}