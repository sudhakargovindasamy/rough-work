package com.universaldatabasegateway;

import com.universaldatabasegateway.config.GatewaySecurityProperties;
import com.universaldatabasegateway.exception.SecurityPolicyException;
import com.universaldatabasegateway.security.NetworkPolicyValidator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NetworkPolicyValidatorTest {

    private NetworkPolicyValidator strictValidator() {
        var props = new GatewaySecurityProperties(
                new GatewaySecurityProperties.Jwt("x", "iss", 60),
                new GatewaySecurityProperties.Cors(List.of()),
                new GatewaySecurityProperties.Encryption("", "v1"),
                new GatewaySecurityProperties.Bootstrap(false, "", "", "", "", ""),
                new GatewaySecurityProperties.RateLimit(false, 10, 10, 10),
                new GatewaySecurityProperties.NetworkPolicy(false, false, true, "", "", "5432,3306,1521,1433")
        );
        return new NetworkPolicyValidator(props);
    }

    @Test
    void blocksCloudMetadataAndLoopbackAndDisallowedPorts() {
        NetworkPolicyValidator v = strictValidator();
        assertThrows(SecurityPolicyException.class, () -> v.validateTarget("169.254.169.254", 5432));
        assertThrows(SecurityPolicyException.class, () -> v.validateTarget("127.0.0.1", 5432));
        assertThrows(SecurityPolicyException.class, () -> v.validateTarget("10.0.0.5", 5432));
        assertThrows(SecurityPolicyException.class, () -> v.validateTarget("192.168.1.10", 5432));
        assertThrows(SecurityPolicyException.class, () -> v.validateTarget("8.8.8.8", 22));
    }

    @Test
    void permitsExplicitlyAllowedPublicIpOnDbPort() {
        NetworkPolicyValidator v = strictValidator();
        assertDoesNotThrow(() -> v.validateTarget("8.8.8.8", 5432));
    }
}
