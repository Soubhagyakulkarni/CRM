package com.example.crm.config;

import com.example.crm.entity.InsightSource;
import com.example.crm.entity.Lead;
import com.example.crm.entity.LeadInsight;
import com.example.crm.entity.LeadStatus;
import com.example.crm.entity.LeadTier;
import com.example.crm.entity.LeadUrgency;
import com.example.crm.entity.Role;
import com.example.crm.entity.User;
import com.example.crm.repository.LeadInsightRepository;
import com.example.crm.repository.LeadRepository;
import com.example.crm.repository.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;

/**
 * Seeds sample accounts and leads when running under the local {@code demo} profile.
 */
@Configuration
@Profile("demo")
public class DemoDataInitializer {

    /**
     * Populates demo users and sample leads if the in-memory database is empty.
     *
     * @param userRepository user persistence
     * @param leadRepository lead persistence
     * @param leadInsightRepository lead-insight persistence
     * @param passwordEncoder password encoder configured by security
     * @return startup runner for demo data
     */
    @Bean
    CommandLineRunner seedDemoData(
            UserRepository userRepository,
            LeadRepository leadRepository,
            LeadInsightRepository leadInsightRepository,
            PasswordEncoder passwordEncoder) {
        return args -> {
            User seller = ensureUser(userRepository, passwordEncoder,
                    "seller", "seller@crm.local", "demo1234", Role.SALES);
            ensureUser(userRepository, passwordEncoder,
                    "manager", "manager@crm.local", "demo1234", Role.MANAGER);
            ensureUser(userRepository, passwordEncoder,
                    "admin", "admin@crm.local", "demo1234", Role.ADMIN);

            if (leadRepository.count() == 0) {
                Lead hotLead = createLead(
                        leadRepository,
                        seller,
                        "Ava Stone",
                        "Northwind Logistics",
                        "ava.stone@northwind.example",
                        "50 CRM seats with workflow automation",
                        new BigDecimal("120000"),
                        LeadStatus.QUALIFIED,
                        LeadUrgency.HIGH);
                createInsight(leadInsightRepository, hotLead, 75, LeadTier.HOT,
                        "Budget 120000 is in the large band: +30 points.\nUrgency keyword \"urgent\": +25 points.\nA decision-maker is mentioned: +20 points.",
                        "Schedule an executive demo this week.",
                        "Spoke with Ava Stone (VP Operations). Budget is $120,000 and rollout is urgent.");

                Lead warmLead = createLead(
                        leadRepository,
                        seller,
                        "Jordan Lee",
                        "Acme Retail",
                        "jordan.lee@acme.example",
                        "Pipeline reporting upgrade",
                        new BigDecimal("50000"),
                        LeadStatus.WON,
                        LeadUrgency.MEDIUM);
                createInsight(leadInsightRepository, warmLead, 45, LeadTier.WARM,
                        "Budget 50000 is in the medium band: +20 points.\nUrgency keyword \"this week\": +25 points.",
                        "Confirm onboarding timeline.",
                        "Jordan requested a proposal this week with a $50,000 budget.");
            }
        };
    }

    private User ensureUser(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            String username,
            String email,
            String rawPassword,
            Role role) {
        return userRepository.findByUsername(username)
                .orElseGet(() -> userRepository.save(
                        new User(username, passwordEncoder.encode(rawPassword), email, role)));
    }

    private Lead createLead(
            LeadRepository leadRepository,
            User assignedUser,
            String name,
            String company,
            String email,
            String need,
            BigDecimal budget,
            LeadStatus status,
            LeadUrgency urgency) {
        Lead lead = new Lead();
        lead.setAssignedUser(assignedUser);
        lead.setName(name);
        lead.setCompany(company);
        lead.setEmail(email);
        lead.setNeed(need);
        lead.setBudget(budget);
        lead.setStatus(status);
        lead.setUrgency(urgency);
        return leadRepository.save(lead);
    }

    private void createInsight(
            LeadInsightRepository insightRepository,
            Lead lead,
            int score,
            LeadTier tier,
            String reasons,
            String nextAction,
            String rawNotes) {
        LeadInsight insight = new LeadInsight();
        insight.setLead(lead);
        insight.setScore(score);
        insight.setTier(tier);
        insight.setScoreReasons(reasons);
        insight.setNextAction(nextAction);
        insight.setDraftEmail("");
        insight.setRawNotes(rawNotes);
        insight.setSource(InsightSource.RULE_BASED);
        insight.setScoreSource(InsightSource.RULE_BASED);
        insightRepository.save(insight);
    }
}
