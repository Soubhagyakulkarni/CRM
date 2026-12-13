package com.example.crm.repository;

import com.example.crm.entity.Lead;
import com.example.crm.entity.LeadStatus;
import com.example.crm.entity.Role;
import com.example.crm.dto.MonthlyLeadAggregate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Database operations for CRM leads.
 */
public interface LeadRepository extends JpaRepository<Lead, Long> {

    /**
     * Finds leads whose names contain the supplied text, ignoring case.
     *
     * @param name text to search for
     * @return matching leads
     */
    List<Lead> findByNameContainingIgnoreCase(String name);

    /**
     * Finds leads with the supplied sales lifecycle status.
     *
     * @param status lead status to match
     * @return matching leads
     */
    List<Lead> findByStatus(LeadStatus status);

    /**
     * Finds the most recently created lead assigned to a user with the supplied role.
     *
     * @param role assigned user's role
     * @return latest matching lead when one exists
     */
    Optional<Lead> findTopByAssignedUser_RoleOrderByIdDesc(Role role);

    /**
     * Counts leads by their creation month and current WON/LOST status.
     *
     * @param start inclusive start of the report period
     * @param end exclusive end of the report period
     * @param wonStatus won status value
     * @param lostStatus lost status value
     * @return one aggregate row per month containing leads
     */
    @Query("""
            select year(l.createdAt) as reportYear,
                   month(l.createdAt) as reportMonth,
                   count(l) as newLeads,
                   sum(case when l.status = :wonStatus then 1 else 0 end) as wonLeads,
                   sum(case when l.status = :lostStatus then 1 else 0 end) as lostLeads
            from Lead l
            where l.createdAt >= :start and l.createdAt < :end
            group by year(l.createdAt), month(l.createdAt)
            order by year(l.createdAt), month(l.createdAt)
            """)
    List<MonthlyLeadAggregate> findMonthlyLeadAggregates(
            @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end,
            @Param("wonStatus") LeadStatus wonStatus,
            @Param("lostStatus") LeadStatus lostStatus);
}
