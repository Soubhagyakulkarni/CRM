package com.example.crm.service;

import com.example.crm.entity.Role;
import com.example.crm.entity.Lead;
import com.example.crm.entity.User;
import com.example.crm.repository.LeadRepository;
import com.example.crm.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Verifies ordered round-robin assignment and the missing-sales-user case.
 */
class RoundRobinLeadAssignmentServiceTest {

    @Test
    void cyclesThroughSalesUsersInIdOrder() {
        User first = new User("first", "encoded", "first@example.com", Role.SALES);
        first.setId(1L);
        User second = new User("second", "encoded", "second@example.com", Role.SALES);
        second.setId(2L);
        UserRepository userRepository = mock(UserRepository.class);
        LeadRepository leadRepository = mock(LeadRepository.class);
        when(userRepository.findByRoleOrderByIdAsc(Role.SALES)).thenReturn(List.of(first, second));
        Lead firstLead = new Lead();
        firstLead.setAssignedUser(first);
        Lead secondLead = new Lead();
        secondLead.setAssignedUser(second);
        List<Optional<Lead>> previousAssignments =
                List.of(Optional.empty(), Optional.of(firstLead), Optional.of(secondLead));
        AtomicInteger callNumber = new AtomicInteger();
        when(leadRepository.findTopByAssignedUser_RoleOrderByIdDesc(Role.SALES))
                .thenAnswer(invocation -> previousAssignments.get(callNumber.getAndIncrement()));
        RoundRobinLeadAssignmentService service = new RoundRobinLeadAssignmentService(userRepository, leadRepository);

        assertEquals(first, service.nextSalesUser());
        assertEquals(second, service.nextSalesUser());
        assertEquals(first, service.nextSalesUser());
    }

    @Test
    void rejectsAssignmentWhenThereAreNoSalesUsers() {
        UserRepository userRepository = mock(UserRepository.class);
        LeadRepository leadRepository = mock(LeadRepository.class);
        when(userRepository.findByRoleOrderByIdAsc(Role.SALES)).thenReturn(List.of());
        RoundRobinLeadAssignmentService service = new RoundRobinLeadAssignmentService(userRepository, leadRepository);

        assertThrows(IllegalStateException.class, service::nextSalesUser);
    }
}
