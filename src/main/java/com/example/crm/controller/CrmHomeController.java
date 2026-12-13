package com.example.crm.controller;

import com.example.crm.entity.Role;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Sends authenticated users to a page available for their CRM role.
 */
@Controller
public class CrmHomeController {

    /**
     * Routes managers to their dashboard and sales/admin users to Lead Copilot.
     *
     * @param authentication current authenticated principal
     * @return role-appropriate page redirect
     */
    @GetMapping("/")
    public String home(Authentication authentication) {
        boolean isManagerOnly = hasRole(authentication, Role.MANAGER) && !hasRole(authentication, Role.ADMIN);
        return isManagerOnly ? "redirect:/manager/dashboard" : "redirect:/lead-copilot";
    }

    private boolean hasRole(Authentication authentication, Role role) {
        String authorityName = "ROLE_" + role.name();
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals(authorityName));
    }
}
