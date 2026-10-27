package com.securedata.sdshare.web;

import com.securedata.sdshare.model.ChainTransaction;
import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.ChainTransactionRepository;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.UserService;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@Controller
public class LedgerController {

    private static final int PAGE_SIZE = 20;

    private final UserService users;
    private final ChainTransactionRepository txRepo;

    public LedgerController(UserService users, ChainTransactionRepository txRepo) {
        this.users = users;
        this.txRepo = txRepo;
    }

    @GetMapping("/ledger")
    public String ledger(@AuthenticationPrincipal AppUserDetails principal,
                         @RequestParam(defaultValue = "0") int page, Model model) {
        User me = users.requireActive(principal.getId());
        int current = Math.max(0, page);
        model.addAttribute("transactions", load(me, current));
        model.addAttribute("page", current);
        model.addAttribute("hasNext", !load(me, current + 1).isEmpty());
        return "ledger";
    }

    private List<ChainTransaction> load(User me, int page) {
        PageRequest request = PageRequest.of(page, PAGE_SIZE);
        return me.getRole() == Role.ADMIN
                ? txRepo.findAllByOrderByIdDesc(request)
                : txRepo.findRelevantTo(me.getEmail(), me.getId(), request);
    }
}