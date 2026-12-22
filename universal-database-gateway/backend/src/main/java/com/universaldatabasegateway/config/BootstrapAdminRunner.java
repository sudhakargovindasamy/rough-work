package com.universaldatabasegateway.config;

import com.universaldatabasegateway.model.Role;
import com.universaldatabasegateway.model.Tenant;
import com.universaldatabasegateway.model.User;
import com.universaldatabasegateway.repository.RoleRepository;
import com.universaldatabasegateway.repository.TenantRepository;
import com.universaldatabasegateway.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

/**
 * Optionally creates an initial tenant + admin account ONLY when explicitly enabled
 * via environment variables (GATEWAY_BOOTSTRAP_ENABLED=true and GATEWAY_BOOTSTRAP_ADMIN_PASSWORD set).
 * Never hardcodes production credentials.
 */
@Component
public class BootstrapAdminRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapAdminRunner.class);

    private final GatewaySecurityProperties properties;
    private final TenantRepository tenantRepository;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public BootstrapAdminRunner(GatewaySecurityProperties properties,
                                TenantRepository tenantRepository,
                                RoleRepository roleRepository,
                                UserRepository userRepository,
                                PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.tenantRepository = tenantRepository;
        this.roleRepository = roleRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        GatewaySecurityProperties.Bootstrap b = properties.bootstrap();
        if (!b.enabled()) {
            return;
        }
        if (b.adminPassword() == null || b.adminPassword().length() < 12) {
            log.warn("Bootstrap enabled but GATEWAY_BOOTSTRAP_ADMIN_PASSWORD is missing or shorter than 12 characters. Skipping.");
            return;
        }

        ensureRole("ROLE_ADMIN", "Tenant administrator");
        ensureRole("ROLE_USER", "Standard user");
        ensureRole("ROLE_QUERY_EDITOR", "Query editor with authorized write access");
        ensureRole("ROLE_READONLY", "Read-only metadata and data viewer");

        Tenant tenant = tenantRepository.findBySlug(b.tenantSlug()).orElseGet(() -> {
            Tenant t = new Tenant();
            t.setName(b.tenantName());
            t.setSlug(b.tenantSlug());
            t.setActive(true);
            return tenantRepository.save(t);
        });

        if (userRepository.existsByUsernameIgnoreCase(b.adminUsername())) {
            return;
        }

        Role adminRole = roleRepository.findByName("ROLE_ADMIN").orElseThrow();
        User admin = new User();
        admin.setTenant(tenant);
        admin.setUsername(b.adminUsername());
        admin.setEmail(b.adminEmail());
        admin.setFullName("Gateway Administrator");
        admin.setPasswordHash(passwordEncoder.encode(b.adminPassword()));
        admin.setRoles(Set.of(adminRole));
        userRepository.save(admin);

        log.info("Bootstrapped initial admin user '{}' for tenant '{}'. Disable GATEWAY_BOOTSTRAP_ENABLED after first login.",
                b.adminUsername(), b.tenantSlug());
    }

    private void ensureRole(String name, String description) {
        if (roleRepository.findByName(name).isEmpty()) {
            roleRepository.save(new Role(UUID.randomUUID(), name, description));
        }
    }
}
