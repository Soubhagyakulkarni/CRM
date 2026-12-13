package com.example.crm.security;

import com.example.crm.entity.User;
import com.example.crm.repository.UserRepository;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Loads CRM accounts and maps their roles to Spring Security authorities.
 */
@Service
public class CrmUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    /**
     * Creates the account loader.
     *
     * @param userRepository CRM user persistence
     */
    public CrmUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * Loads the account used by Spring Security's form login.
     *
     * @param username login name
     * @return authenticated account details
     * @throws UsernameNotFoundException when the login name does not exist
     */
    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("CRM account was not found."));
        return new org.springframework.security.core.userdetails.User(
                user.getUsername(),
                user.getPassword(),
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())));
    }
}
