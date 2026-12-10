package de.heinzdanner.produktkompass.user;

import de.heinzdanner.produktkompass.audit.AuditLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class AccountSecurityIntegrationTest {
    private static final String ORIGINAL = "original synthetic passphrase";
    private static final String NEW_PASSWORD = "changed synthetic passphrase";
    private static final String OLD_EMAIL = "old@example.org";
    private static final String NEW_EMAIL = "new@example.org";
    @Autowired private WebApplicationContext context;
    @Autowired private AppUserService accounts;
    @Autowired private AppUserRepository users;
    @Autowired private AccountRecoveryService recovery;
    @Autowired private PasswordEncoder passwords;
    @Autowired private TransactionTemplate transactions;
    @Autowired private AuditLogRepository audit;
    @Autowired @Qualifier("recoveryExecutor") private ThreadPoolTaskExecutor executor;
    @MockitoBean private RecoveryMailService mail;
    private MockMvc mvc;
    private String username;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        username = "security-" + UUID.randomUUID();
        accounts.registerUser(username, ORIGINAL, Role.USER);
    }

    @Test
    void passwordChangeLogsOutCurrentAndRevokesOtherWebAndApiSessions() throws Exception {
        verifiedAddress();
        recovery.requestPasswordReset(username);
        MockHttpSession current = login(ORIGINAL);
        MockHttpSession other = login(ORIGINAL);
        var api = mvc.perform(get("/api/v1/csrf").with(httpBasic(username, ORIGINAL)))
                .andExpect(status().isOk()).andReturn();
        var apiSession = (MockHttpSession) api.getRequest().getSession(false);
        mvc.perform(post("/account/password").session(current).with(csrf())
                        .param("currentPassword", ORIGINAL).param("newPassword", NEW_PASSWORD)
                        .param("confirmPassword", NEW_PASSWORD).param("redirect", "https://invalid.example.org"))
                .andExpect(redirectedUrl("/login?passwordChanged"));
        assertThat(current.isInvalid()).isTrue();
        var changed = account();
        assertThat(changed.getCredentialVersion()).isEqualTo(1);
        assertThat(changed.getResetTokenHash()).isNull();
        assertThat(changed.getResetExpiresAt()).isNull();
        assertThat(passwords.matches(NEW_PASSWORD, changed.getPassword())).isTrue();
        verify(mail).sendPasswordChanged(OLD_EMAIL);
        assertThat(audit.findAll()).anySatisfy(log -> {
            assertThat(log.getEntityId()).isEqualTo(changed.getId());
            assertThat(log.getAction()).isEqualTo("PASSWORD_CHANGED");
            assertThat(log.getDetails()).doesNotContain(ORIGINAL, NEW_PASSWORD, OLD_EMAIL);
        });
        mvc.perform(get("/account").session(other)).andExpect(redirectedUrl("/login?expired"));
        assertThat(other.isInvalid()).isTrue();
        assertThat(apiSession).isNotNull();
        mvc.perform(get("/api/v1/users/me").session(apiSession)).andExpect(status().isUnauthorized());
        assertThat(apiSession.isInvalid()).isTrue();
        mvc.perform(post("/login").with(csrf()).param("username", username).param("password", ORIGINAL))
                .andExpect(redirectedUrl("/login?error"));
        login(NEW_PASSWORD);
        String loginPage = mvc.perform(get("/login").param("passwordChanged", ""))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(loginPage).contains("Alle bisherigen Sitzungen wurden beendet");
    }

    @Test
    void invalidPasswordChangesUsePrgWithoutSecretsInFlashModelOrLogs(CapturedOutput output) throws Exception {
        String[][] attempts = {
                {"wrong-current-secret", NEW_PASSWORD, NEW_PASSWORD},
                {ORIGINAL, "short-secret", "short-secret"},
                {ORIGINAL, ORIGINAL, ORIGINAL},
                {ORIGINAL, NEW_PASSWORD, "mismatched-secret"},
                {ORIGINAL, "ä".repeat(37), "ä".repeat(37)}
        };
        for (String[] attempt : attempts) {
            var failed = mvc.perform(post("/account/password").with(user(username)).with(csrf())
                            .param("currentPassword", attempt[0]).param("newPassword", attempt[1])
                            .param("confirmPassword", attempt[2]))
                    .andExpect(redirectedUrl("/account#sicherheit")).andReturn();
            assertThat(failed.getFlashMap().keySet()).containsExactly("securityError");
            var page = mvc.perform(get("/account").with(user(username)).flashAttrs(failed.getFlashMap()))
                    .andExpect(status().isOk()).andReturn();
            assertThat(page.getResponse().getContentAsString()).doesNotContain(attempt);
            assertThat(page.getModelAndView().getModel()).doesNotContainKeys(
                    "currentPassword", "newPassword", "confirmPassword");
        }
        assertThat(account().getCredentialVersion()).isZero();
        assertThat(passwords.matches(ORIGINAL, account().getPassword())).isTrue();
        assertThat(output).doesNotContain(ORIGINAL, NEW_PASSWORD, "wrong-current-secret", "short-secret", "mismatched-secret");
        verify(mail, never()).sendPasswordChanged(anyString());
    }

    @Test
    void passwordChangeWithoutVerifiedAddressDoesNotSendMail() throws Exception {
        mvc.perform(post("/account/password").session(login(ORIGINAL)).with(csrf())
                        .param("currentPassword", ORIGINAL).param("newPassword", NEW_PASSWORD)
                        .param("confirmPassword", NEW_PASSWORD))
                .andExpect(redirectedUrl("/login?passwordChanged"));
        verify(mail, never()).sendPasswordChanged(anyString());
    }

    @Test
    void newSecurityActionsRequireCsrfAndAuthenticatedActiveUnlockedAccount() throws Exception {
        for (String path : new String[]{"/account/password", "/account/security/email-change"}) {
            mvc.perform(post(path).with(user(username))).andExpect(status().isForbidden());
            mvc.perform(post(path).with(user(username)).with(csrf().useInvalidToken()))
                    .andExpect(status().isForbidden());
            mvc.perform(post(path).with(csrf())).andExpect(redirectedUrl("/login"));
        }
        transactions.executeWithoutResult(status -> users.findByUsernameForUpdate(username).orElseThrow()
                .setLockedUntil(LocalDateTime.now().plusMinutes(15)));
        assertThatThrownBy(() -> recovery.changePassword(username, ORIGINAL, NEW_PASSWORD, NEW_PASSWORD))
                .hasMessageContaining("Passwortbestätigung");
        assertThatThrownBy(() -> recovery.requestEmailChange(username, ORIGINAL, NEW_EMAIL))
                .hasMessageContaining("Passwortbestätigung");
        transactions.executeWithoutResult(status -> {
            var account = users.findByUsernameForUpdate(username).orElseThrow();
            account.setLockedUntil(null);
            account.setEnabled(false);
        });
        assertThatThrownBy(() -> recovery.changePassword(username, ORIGINAL, NEW_PASSWORD, NEW_PASSWORD))
                .hasMessageContaining("Passwortbestätigung");
        assertThatThrownBy(() -> recovery.requestEmailChange(username, ORIGINAL, NEW_EMAIL))
                .hasMessageContaining("Passwortbestätigung");
        assertThat(account().getCredentialVersion()).isZero();
    }

    @Test
    void addressChangeKeepsOldAddressUntilConfirmationAndNotifiesItTwice(CapturedOutput output) throws Exception {
        verifiedAddress();
        clearInvocations(mail);
        requestChange(NEW_EMAIL);
        String token = changeToken(NEW_EMAIL, 1);
        assertThat(account().getRecoveryEmail()).isEqualTo(OLD_EMAIL);
        assertThat(account().isRecoveryEmailVerified()).isTrue();
        assertThat(account().getPendingRecoveryEmail()).isEqualTo(NEW_EMAIL);
        assertThat(account().getVerificationTokenHash()).hasSize(64).isNotEqualTo(token);
        assertThat(account().getVerificationExpiresAt()).isAfter(LocalDateTime.now().plusMinutes(29));
        verify(mail).sendEmailChangeRequested(OLD_EMAIL);
        verify(mail, never()).sendEmailChanged(anyString());
        String page = mvc.perform(get("/account").with(user(username)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();
        assertThat(page).contains(OLD_EMAIL, NEW_EMAIL, "ausstehend", "action=\"/account/security/email-change\"",
                "action=\"/account/password\"", "name=\"_csrf\"");
        assertThat(page).doesNotContain("noch nicht vorgesehen");
        mvc.perform(get("/verify-email").param("token", token)).andExpect(status().isOk());
        assertThat(account().getRecoveryEmail()).isEqualTo(OLD_EMAIL);
        mvc.perform(post("/verify-email").with(csrf()).param("token", token))
                .andExpect(redirectedUrl("/login?emailVerified"));
        assertThat(account().getRecoveryEmail()).isEqualTo(NEW_EMAIL);
        assertThat(account().isRecoveryEmailVerified()).isTrue();
        assertThat(account().getPendingRecoveryEmail()).isNull();
        assertThat(account().getVerificationTokenHash()).isNull();
        verify(mail).sendEmailChanged(OLD_EMAIL);
        assertThat(audit.findAll()).anySatisfy(log -> {
            assertThat(log.getEntityId()).isEqualTo(account().getId());
            assertThat(log.getAction()).isEqualTo("EMAIL_CHANGED");
        });
        mvc.perform(post("/verify-email").with(csrf()).param("token", token)).andExpect(status().isBadRequest());
        assertThat(output).doesNotContain(OLD_EMAIL, NEW_EMAIL, token, ORIGINAL);
    }

    @Test
    void secondRequestReplacesPendingAddressAndInvalidatesPreviousLink() throws Exception {
        verifiedAddress();
        clearInvocations(mail);
        requestChange(NEW_EMAIL);
        String oldToken = changeToken(NEW_EMAIL, 1);
        assertThatThrownBy(() -> recovery.requestEmailChange(username, ORIGINAL, "second@example.org"))
                .hasMessageContaining("Minute");
        allowVerification();
        requestChange("second@example.org");
        String currentToken = changeToken("second@example.org", 1);
        assertThat(currentToken).isNotEqualTo(oldToken);
        assertThat(account().getPendingRecoveryEmail()).isEqualTo("second@example.org");
        mvc.perform(post("/verify-email").with(csrf()).param("token", oldToken)).andExpect(status().isBadRequest());
        assertThat(account().getRecoveryEmail()).isEqualTo(OLD_EMAIL);
        mvc.perform(post("/verify-email").with(csrf()).param("token", currentToken))
                .andExpect(redirectedUrl("/login?emailVerified"));
        assertThat(account().getRecoveryEmail()).isEqualTo("second@example.org");
        verify(mail, times(2)).sendEmailChangeRequested(OLD_EMAIL);
        verify(mail).sendEmailChanged(OLD_EMAIL);
    }

    @Test
    void resetDuringPendingChangeGoesToOldAddressAndCancelsPendingChange() throws Exception {
        verifiedAddress();
        clearInvocations(mail);
        requestChange(NEW_EMAIL);
        String changeToken = changeToken(NEW_EMAIL, 1);
        // Run the public forgot-password request, including its asynchronous service invocation.
        mvc.perform(post("/forgot-password").with(csrf()).param("username", username))
                .andExpect(redirectedUrl("/forgot-password?submitted"));
        executor.submit(() -> {}).get(5, java.util.concurrent.TimeUnit.SECONDS);
        var reset = ArgumentCaptor.forClass(String.class);
        verify(mail).sendReset(eq(OLD_EMAIL), reset.capture());
        verify(mail, never()).sendReset(eq(NEW_EMAIL), anyString());
        assertThat(account().getRecoveryEmail()).isEqualTo(OLD_EMAIL);
        recovery.resetPassword(reset.getValue(), NEW_PASSWORD);
        assertThat(account().getPendingRecoveryEmail()).isNull();
        assertThatThrownBy(() -> recovery.verifyEmail(changeToken)).hasMessageContaining("ungültig");
        assertThat(account().getRecoveryEmail()).isEqualTo(OLD_EMAIL);
        verify(mail).sendPasswordChanged(OLD_EMAIL);
    }

    @Test
    void discardingPendingChangeInvalidatesLinkAndKeepsOldAddress() throws Exception {
        verifiedAddress();
        clearInvocations(mail);
        requestChange(NEW_EMAIL);
        String token = changeToken(NEW_EMAIL, 1);
        assertThat(mvc.perform(get("/account").with(user(username))).andReturn().getResponse().getContentAsString())
                .contains("action=\"/account/security/email-change/discard\"", "Änderung verwerfen");
        mvc.perform(post("/account/security/email-change/discard").with(user(username)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/account/security/email-change/discard").with(user(username)).with(csrf()))
                .andExpect(redirectedUrl("/account#sicherheit"));
        assertThat(account().getPendingRecoveryEmail()).isNull();
        assertThat(account().getRecoveryEmail()).isEqualTo(OLD_EMAIL);
        assertThat(account().isRecoveryEmailVerified()).isTrue();
        mvc.perform(post("/verify-email").with(csrf()).param("token", token)).andExpect(status().isBadRequest());
        assertThat(account().getRecoveryEmail()).isEqualTo(OLD_EMAIL);
        verify(mail, never()).sendEmailChanged(anyString());
    }

    @Test
    void expiredChangeTokenKeepsOldVerifiedAddress() throws Exception {
        verifiedAddress();
        clearInvocations(mail);
        requestChange(NEW_EMAIL);
        String token = changeToken(NEW_EMAIL, 1);
        transactions.executeWithoutResult(status -> {
            var account = users.findByUsernameForUpdate(username).orElseThrow();
            account.requestRecoveryEmailChange(NEW_EMAIL, account.getVerificationTokenHash(),
                    LocalDateTime.now().minusSeconds(1), LocalDateTime.now().minusMinutes(31));
        });
        mvc.perform(post("/verify-email").with(csrf()).param("token", token)).andExpect(status().isBadRequest());
        assertThat(account().getRecoveryEmail()).isEqualTo(OLD_EMAIL);
        assertThat(account().isRecoveryEmailVerified()).isTrue();
        assertThat(account().getPendingRecoveryEmail()).isEqualTo(NEW_EMAIL);
        verify(mail, never()).sendEmailChanged(anyString());
    }

    @Test
    void invalidAddressChangeDoesNotSendMailOrAlterAddress() throws Exception {
        assertThatThrownBy(() -> recovery.requestEmailChange(username, ORIGINAL, NEW_EMAIL))
                .hasMessageContaining("zuerst");
        verifiedAddress();
        clearInvocations(mail);
        for (String[] attempt : new String[][]{
                {"wrong-email-secret", NEW_EMAIL}, {ORIGINAL, OLD_EMAIL.toUpperCase(java.util.Locale.ROOT)},
                {ORIGINAL, "not-an-address"}, {ORIGINAL, "bad\r\n@example.org"}, {ORIGINAL, ""}}) {
            var failed = mvc.perform(post("/account/security/email-change").with(user(username)).with(csrf())
                            .param("password", attempt[0]).param("email", attempt[1]))
                    .andExpect(redirectedUrl("/account#sicherheit")).andReturn();
            assertThat(failed.getFlashMap().keySet()).containsExactly("securityError");
            assertThat(failed.getFlashMap().values().toString()).doesNotContain(attempt[0]);
        }
        assertThat(account().getRecoveryEmail()).isEqualTo(OLD_EMAIL);
        assertThat(account().getPendingRecoveryEmail()).isNull();
        verify(mail, never()).sendVerification(anyString(), anyString());
        verify(mail, never()).sendEmailChangeRequested(anyString());
    }

    @Test
    void mailFailuresRollBackPasswordRequestAndConfirmationWithoutSensitiveLogs(CapturedOutput output) throws Exception {
        verifiedAddress();
        MockHttpSession session = login(ORIGINAL);
        doThrow(new RecoveryMailService.DeliveryException()).when(mail).sendPasswordChanged(OLD_EMAIL);
        var failed = mvc.perform(post("/account/password").session(session).with(csrf())
                        .param("currentPassword", ORIGINAL).param("newPassword", NEW_PASSWORD)
                        .param("confirmPassword", NEW_PASSWORD))
                .andExpect(redirectedUrl("/account#sicherheit")).andReturn();
        assertThat(failed.getFlashMap().keySet()).containsExactly("securityError");
        assertThat(session.isInvalid()).isFalse();
        assertThat(account().getCredentialVersion()).isZero();
        doThrow(new RecoveryMailService.DeliveryException()).when(mail).sendEmailChangeRequested(OLD_EMAIL);
        assertThatThrownBy(() -> recovery.requestEmailChange(username, ORIGINAL, NEW_EMAIL))
                .isInstanceOf(RecoveryMailService.DeliveryException.class);
        assertThat(account().getPendingRecoveryEmail()).isNull();
        org.mockito.Mockito.reset(mail);
        requestChange(NEW_EMAIL);
        String token = changeToken(NEW_EMAIL, 1);
        doThrow(new RecoveryMailService.DeliveryException()).when(mail).sendEmailChanged(OLD_EMAIL);
        mvc.perform(post("/verify-email").with(csrf()).param("token", token))
                .andExpect(status().isServiceUnavailable());
        assertThat(account().getRecoveryEmail()).isEqualTo(OLD_EMAIL);
        assertThat(account().getPendingRecoveryEmail()).isEqualTo(NEW_EMAIL);
        assertThat(account().getVerificationTokenHash()).isNotNull();
        assertThat(output).doesNotContain(ORIGINAL, NEW_PASSWORD, OLD_EMAIL, NEW_EMAIL, token);
    }

    private AppUser account() {
        return users.findByUsername(username).orElseThrow();
    }

    private MockHttpSession login(String password) throws Exception {
        var result = mvc.perform(post("/login").with(csrf()).param("username", username).param("password", password))
                .andExpect(redirectedUrl("/")).andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        return session;
    }

    private void verifiedAddress() {
        recovery.requestVerification(username, ORIGINAL, OLD_EMAIL);
        var token = ArgumentCaptor.forClass(String.class);
        verify(mail).sendVerification(eq(OLD_EMAIL), token.capture());
        recovery.verifyEmail(token.getValue());
        allowVerification();
    }

    private void allowVerification() {
        transactions.executeWithoutResult(status -> {
            var account = users.findByUsernameForUpdate(username).orElseThrow();
            if (account.getPendingRecoveryEmail() != null) {
                account.requestRecoveryEmailChange(account.getPendingRecoveryEmail(), account.getVerificationTokenHash(),
                        account.getVerificationExpiresAt(), LocalDateTime.now().minusMinutes(2));
            } else {
                // Reuse the existing entity method to adjust time without adding test-only production setters.
                account.requestEmailVerification(account.getRecoveryEmail(), account.getVerificationTokenHash(),
                        account.getVerificationExpiresAt(), LocalDateTime.now().minusMinutes(2));
                account.confirmRecoveryEmail();
            }
        });
    }

    private void requestChange(String email) throws Exception {
        mvc.perform(post("/account/security/email-change").with(user(username)).with(csrf())
                        .param("email", email).param("password", ORIGINAL))
                .andExpect(redirectedUrl("/account#sicherheit"));
    }

    private String changeToken(String email, int count) {
        var token = ArgumentCaptor.forClass(String.class);
        verify(mail, times(count)).sendVerification(eq(email), token.capture());
        return token.getValue();
    }
}
