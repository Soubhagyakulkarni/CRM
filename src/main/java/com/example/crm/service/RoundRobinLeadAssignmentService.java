package com.example.crm.service;

import com.example.crm.entity.Lead;
import com.example.crm.entity.Role;
import com.example.crm.entity.User;
import com.example.crm.repository.LeadRepository;
import com.example.crm.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Assigns new leads to sales users in a database-serialized round-robin sequence.
 */
@Service
public class RoundRobinLeadAssignmentService {

    private final UserRepository userRepository;
    private final LeadRepository leadRepository;

    /**
     * Creates the assignment service.
     *
     * @param userRepository user lookup and sales-user listing
     * @param leadRepository finds the most recent round-robin assignment
     */
    public RoundRobinLeadAssignmentService(UserRepository userRepository, LeadRepository leadRepository) {
        this.userRepository = userRepository;
        this.leadRepository = leadRepository;
    }

    /**
     * Returns the next sales user, starting again at the first user after the last.
     *
     * @return next sales user in ascending user-id order
     * @throws IllegalStateException when the CRM has no sales users
     */
    @Transactional
    public User nextSalesUser() {
        List<User> salesUsers = userRepository.findByRoleOrderByIdAsc(Role.SALES);
        if (salesUsers.isEmpty()) {
            throw new IllegalStateException("Cannot assign a lead because no sales users exist.");
        }

        Optional<Lead> latestLead = leadRepository.findTopByAssignedUser_RoleOrderByIdDesc(Role.SALES);
        if (latestLead.isEmpty()) {
            return salesUsers.get(0);
        }

        Long lastAssignedUserId = latestLead.get().getAssignedUser().getId();
        return findNextSalesUserAfter(salesUsers, lastAssignedUserId);
    }

    private User findNextSalesUserAfter(List<User> salesUsers, Long lastAssignedUserId) {
        for (int index = 0; index < salesUsers.size(); index++) {
            if (Objects.equals(salesUsers.get(index).getId(), lastAssignedUserId)) {
                return salesUsers.get((index + 1) % salesUsers.size());
            }
        }
        // The last lead may belong to a sales user who has since been removed or changed roles.
        return salesUsers.get(0);
    }
}
