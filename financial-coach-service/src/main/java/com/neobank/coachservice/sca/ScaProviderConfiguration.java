package com.neobank.coachservice.sca;

import com.neobank.coachservice.repository.UserTotpCredentialRepository;
import com.neobank.coachservice.sca.totp.TotpScaProvider;
import com.neobank.coachservice.sca.totp.TotpSecretCipher;
import com.neobank.coachservice.sca.totp.TotpService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.web.client.RestClient;

import java.security.SecureRandom;
import java.time.Clock;

/**
 * Choix du fournisseur SCA :
 * <ul>
 *   <li>SCA_TOTP_ENABLED=true : double authentification par application (TOTP), dans le Coach ;</li>
 *   <li>sinon SCA_PROVIDER_ENABLED=true : prestataire externe par HTTP (SCA_PROVIDER_BASE_URL) ;</li>
 *   <li>sinon : aucun, les opérations soumises à la SCA répondent 503.</li>
 * </ul>
 */
@Configuration
public class ScaProviderConfiguration {

    @Configuration
    @ConditionalOnProperty(name = "services.sca.totp.enabled", havingValue = "true")
    static class TotpConfiguration {

        @Bean
        TotpService totpService(
                UserTotpCredentialRepository repository,
                @Value("${services.sca.totp.encryption-key:}") String encryptionKey,
                @Value("${services.sca.totp.issuer:Tadbir}") String issuer) {
            SecureRandom random = new SecureRandom();
            return new TotpService(repository, new TotpSecretCipher(encryptionKey, random), random,
                    Clock.systemUTC(), issuer);
        }

        @Bean
        ScaProvider totpScaProvider(TotpService totpService) {
            return new TotpScaProvider(totpService);
        }
    }

    @Bean
    @ConditionalOnExpression("${services.sca.enabled:false} and !${services.sca.totp.enabled:false}")
    ScaProvider httpScaProvider(RestClient.Builder restClientBuilder, Environment environment) {
        return new HttpScaProvider(restClientBuilder, environment);
    }

    @Bean
    @ConditionalOnExpression("!${services.sca.enabled:false} and !${services.sca.totp.enabled:false}")
    ScaProvider disabledScaProvider() {
        return new DisabledScaProvider();
    }
}
