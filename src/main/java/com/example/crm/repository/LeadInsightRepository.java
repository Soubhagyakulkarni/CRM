package com.example.crm.repository;

import com.example.crm.entity.LeadInsight;
import com.example.crm.entity.LeadTier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Database operations for lead insight history.
 */
public interface LeadInsightRepository extends JpaRepository<LeadInsight, Long> {

    /**
     * Finds insights for a lead, newest first.
     *
     * @param leadId lead identifier
     * @return the lead's insights ordered by creation time descending
     */
    List<LeadInsight> findByLead_IdOrderByCreatedAtDesc(Long leadId);

    /**
     * Counts leads whose latest saved insight has the requested tier.
     *
     * @param tier tier to count
     * @return number of leads currently in that tier
     */
    @Query("""
            select count(insight)
            from LeadInsight insight
            where insight.tier = :tier
              and insight.id = (
                  select max(latest.id)
                  from LeadInsight latest
                  where latest.lead.id = insight.lead.id
              )
            """)
    long countLeadsWithLatestTier(@Param("tier") LeadTier tier);
}
