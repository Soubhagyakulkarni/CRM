package com.example.crm.repository;

import com.example.crm.entity.User;
import com.example.crm.entity.Role;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Database operations for CRM user accounts.
 */
public interface UserRepository extends JpaRepository<User, Long> {

    /**
     * Finds an account by its unique login name.
     *
     * @param username login name
     * @return matching user when one exists
     */
    Optional<User> findByUsername(String username);

    /**
     * Finds sales accounts in stable identifier order for round-robin assignment.
     *
     * @param role role to match
     * @return matching users ordered by id
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<User> findByRoleOrderByIdAsc(Role role);
}
