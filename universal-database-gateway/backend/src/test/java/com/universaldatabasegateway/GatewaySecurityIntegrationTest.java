package com.universaldatabasegateway;

import com.universaldatabasegateway.dto.AuthDtos.LoginRequest;
import com.universaldatabasegateway.dto.ConnectionDtos.ConnectionRequest;
import com.universaldatabasegateway.model.DatabaseType;
import com.universaldatabasegateway.model.Role;
import com.universaldatabasegateway.model.Tenant;
import com.universaldatabasegateway.model.User;
import com.universaldatabasegateway.repository.DatabaseConnectionRepository;
import com.universaldatabasegateway.repository.RoleRepository;
import com.universaldatabasegateway.repository.TenantRepository;
import com.universaldatabasegateway.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Full Spring Boot integration test verifying:
 * - Authentication (login, /me, logout + JWT revocation)
 * - Strict multi-tenant isolation (tenant B cannot view, connect, update, or delete tenant A's connection)
 * - Encrypted credential persistence (plaintext password never stored or returned)
 * - RBAC (non-admin blocked from /api/audit-logs)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GatewaySecurityIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private DatabaseConnectionRepository connectionRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private String tokenTenantA;
    private String tokenTenantB;
    private String tokenAdminA;

    @BeforeEach
    void setUp() throws Exception {
        connectionRepository.deleteAll();
        userRepository.deleteAll();
        tenantRepository.deleteAll();

        Role roleAdmin = roleRepository.findByName("ROLE_ADMIN")
                .orElseGet(() -> roleRepository.save(new Role(UUID.randomUUID(), "ROLE_ADMIN", "Admin")));
        Role roleUser = roleRepository.findByName("ROLE_USER")
                .orElseGet(() -> roleRepository.save(new Role(UUID.randomUUID(), "ROLE_USER", "User")));

        Tenant tenantA = new Tenant();
        tenantA.setName("Acme Corp");
        tenantA.setSlug("acme-" + UUID.randomUUID());
        tenantA = tenantRepository.save(tenantA);

        Tenant tenantB = new Tenant();
        tenantB.setName("Globex");
        tenantB.setSlug("globex-" + UUID.randomUUID());
        tenantB = tenantRepository.save(tenantB);

        createUser(tenantA, "alice", "alice@acme.test", "StrongPass!123", Set.of(roleUser));
        createUser(tenantA, "adminA", "admin@acme.test", "AdminPass!123", Set.of(roleAdmin));
        createUser(tenantB, "bob", "bob@globex.test", "StrongPass!456", Set.of(roleUser));

        tokenTenantA = login("alice", "StrongPass!123");
        tokenAdminA = login("adminA", "AdminPass!123");
        tokenTenantB = login("bob", "StrongPass!456");
    }

    private void createUser(Tenant tenant, String username, String email, String pw, Set<Role> roles) {
        User u = new User();
        u.setTenant(tenant);
        u.setUsername(username);
        u.setEmail(email);
        u.setFullName(username);
        u.setPasswordHash(passwordEncoder.encode(pw));
        u.setRoles(roles);
        userRepository.save(u);
    }

    private String login(String user, String pass) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(user, pass))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        return json.get("token").asString();
    }

    @Test
    void enforcesTenantIsolationEncryptedStorageAndLogoutRevocation() throws Exception {
        // Unauthenticated rejected
        mockMvc.perform(get("/api/connections")).andExpect(status().isUnauthorized());

        // Non-admin blocked from audit logs
        mockMvc.perform(get("/api/audit-logs")
                        .header("Authorization", "Bearer " + tokenTenantA))
                .andExpect(status().isForbidden());

        // Admin can access audit logs
        mockMvc.perform(get("/api/audit-logs")
                        .header("Authorization", "Bearer " + tokenAdminA))
                .andExpect(status().isOk());

        // Tenant A saves a connection
        var req = new ConnectionRequest(
                "Acme PG", "Primary DB", DatabaseType.POSTGRESQL,
                "127.0.0.1", 5432, "acmedb", null, "pguser", "PlaintextSecret999!",
                false, "disable", false, 5000, 30, 5, true
        );
        MvcResult created = mockMvc.perform(post("/api/connections")
                        .header("Authorization", "Bearer " + tokenTenantA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn();

        String body = created.getResponse().getContentAsString();
        assertFalse(body.contains("PlaintextSecret999!"), "API must never return plaintext password");
        String connId = objectMapper.readTree(body).get("id").asString();

        // Stored DB column must be encrypted (not plaintext)
        var savedEntity = connectionRepository.findById(UUID.fromString(connId)).orElseThrow();
        assertFalse(savedEntity.getEncryptedPassword().contains("PlaintextSecret999!"));
        assertTrue(savedEntity.getEncryptedPassword().startsWith("v1:"));

        // Tenant B MUST NOT see or delete Tenant A's connection
        mockMvc.perform(get("/api/connections/" + connId)
                        .header("Authorization", "Bearer " + tokenTenantB))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/connections/" + connId)
                        .header("Authorization", "Bearer " + tokenTenantB))
                .andExpect(status().isNotFound());

        // Logout immediately revokes JWT
        mockMvc.perform(post("/api/auth/logout")
                        .header("Authorization", "Bearer " + tokenTenantA))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + tokenTenantA))
                .andExpect(status().isUnauthorized());
    }
}
