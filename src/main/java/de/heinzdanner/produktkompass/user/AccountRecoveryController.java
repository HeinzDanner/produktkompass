package de.heinzdanner.produktkompass.user;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;

@Controller
public class AccountRecoveryController {
    private static final Logger LOG = LoggerFactory.getLogger(AccountRecoveryController.class);
    private final AccountRecoveryService recovery;
    private final ThreadPoolTaskExecutor executor;

    public AccountRecoveryController(AccountRecoveryService recovery,
                                     @Qualifier("recoveryExecutor") ThreadPoolTaskExecutor executor) {
        this.recovery = recovery;
        this.executor = executor;
    }

    @GetMapping("/account/security")
    public String account() {
        return "redirect:/account";
    }

    /**
     * Post/Redirect/Get to the fixed {@code /account} route. Only field error messages and the e-mail
     * value are flashed; the password is never stored or echoed.
     */
    @PostMapping("/account/security/email")
    public String email(Principal principal, @Valid @ModelAttribute("emailRequest") EmailRequest request,
                        BindingResult errors, RedirectAttributes redirect) {
        if (errors.hasErrors()) {
            var emailError = errors.getFieldError("email");
            var passwordError = errors.getFieldError("password");
            if (emailError != null) redirect.addFlashAttribute("emailError", emailError.getDefaultMessage());
            if (passwordError != null) redirect.addFlashAttribute("passwordError", passwordError.getDefaultMessage());
            if (request.email() != null && request.email().length() <= 254) {
                redirect.addFlashAttribute("emailValue", request.email());
            }
            return "redirect:/account";
        }
        recovery.requestVerification(principal.getName(), request.password(), request.email());
        return "redirect:/account?sent";
    }

    /**
     * Changing an already verified address. Errors are flashed as a single message (never the password)
     * and every outcome redirects to the fixed {@code /account#sicherheit} route.
     */
    @PostMapping("/account/security/email-change")
    public String emailChange(Principal principal, @RequestParam(defaultValue = "") String email,
                              @RequestParam(defaultValue = "") String password, RedirectAttributes redirect) {
        if (performSecurityAction(() -> recovery.requestEmailChange(principal.getName(), password, email), redirect)) {
            redirect.addFlashAttribute("securitySuccess", "Bestätigungsnachricht versendet. Prüfe dein E-Mail-Postfach.");
        }
        return "redirect:/account#sicherheit";
    }

    @PostMapping("/account/security/email-change/discard")
    public String discardEmailChange(Principal principal, RedirectAttributes redirect) {
        recovery.discardEmailChange(principal.getName());
        redirect.addFlashAttribute("securitySuccess", "Ausstehende Adressänderung verworfen.");
        return "redirect:/account#sicherheit";
    }

    @PostMapping("/account/password")
    public String password(Principal principal, @RequestParam(defaultValue = "") String currentPassword,
                           @RequestParam(defaultValue = "") String newPassword,
                           @RequestParam(defaultValue = "") String confirmPassword,
                           RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        if (!performSecurityAction(() -> recovery.changePassword(principal.getName(), currentPassword,
                newPassword, confirmPassword), redirect)) {
            return "redirect:/account#sicherheit";
        }
        new SecurityContextLogoutHandler().logout(request, response,
                SecurityContextHolder.getContext().getAuthentication());
        return "redirect:/login?passwordChanged";
    }

    private boolean performSecurityAction(Runnable action, RedirectAttributes redirect) {
        try {
            action.run();
            return true;
        } catch (ResponseStatusException exception) {
            redirect.addFlashAttribute("securityError", exception.getReason());
        } catch (RecoveryMailService.DeliveryException exception) {
            LOG.error("Konto-Recovery: E-Mail-Zustellung fehlgeschlagen.");
            redirect.addFlashAttribute("securityError",
                    "E-Mail-Versand ist derzeit nicht verfügbar. Bitte später erneut versuchen.");
        }
        return false;
    }

    @GetMapping("/forgot-password")
    public String forgot(Model model) {
        model.addAttribute("forgotRequest", new ForgotRequest(""));
        return "forgot-password";
    }

    @PostMapping("/forgot-password")
    public String forgot(@Valid @ModelAttribute("forgotRequest") ForgotRequest request, BindingResult errors) {
        if (errors.hasErrors()) return "forgot-password";
        try {
            // Queue every valid request, including unknown accounts, so SMTP latency cannot reveal account existence.
            executor.execute(() -> {
                try {
                    recovery.requestPasswordReset(request.username());
                } catch (RecoveryMailService.DeliveryException exception) {
                    LOG.error("Passwort-Recovery: E-Mail-Zustellung fehlgeschlagen.");
                } catch (RuntimeException exception) {
                    LOG.error("Passwort-Recovery: Verarbeitung fehlgeschlagen ({}).",
                            exception.getClass().getSimpleName());
                }
            });
        } catch (TaskRejectedException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Wiederherstellung ist derzeit ausgelastet. Bitte später erneut versuchen.");
        }
        return "redirect:/forgot-password?submitted";
    }

    @GetMapping("/verify-email")
    public String verify(@RequestParam(defaultValue = "") String token, Model model) {
        model.addAttribute("token", token);
        model.addAttribute("verification", true);
        return "recovery-token";
    }

    @PostMapping("/verify-email")
    public String verify(@RequestParam String token) {
        recovery.verifyEmail(token);
        return "redirect:/login?emailVerified";
    }

    @GetMapping("/reset-password")
    public String reset(@RequestParam(defaultValue = "") String token, Model model) {
        model.addAttribute("token", token);
        model.addAttribute("verification", false);
        return "recovery-token";
    }

    @PostMapping("/reset-password")
    public String reset(@RequestParam String token, @RequestParam String password,
                        @RequestParam String confirmPassword) {
        if (!password.equals(confirmPassword)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Die Passwörter stimmen nicht überein.");
        }
        recovery.resetPassword(token, password);
        return "redirect:/login?passwordReset";
    }

    @ExceptionHandler(ResponseStatusException.class)
    public String invalid(ResponseStatusException exception, Model model, HttpServletResponse response) {
        response.setStatus(exception.getStatusCode().value());
        if (exception.getStatusCode().value() == 429) response.setHeader("Retry-After", "60");
        model.addAttribute("recoveryError", exception.getReason());
        return "recovery-error";
    }

    @ExceptionHandler(RecoveryMailService.DeliveryException.class)
    public String delivery(Model model, HttpServletResponse response) {
        LOG.error("Konto-Recovery: E-Mail-Zustellung fehlgeschlagen.");
        response.setStatus(503);
        model.addAttribute("recoveryError", "E-Mail-Versand ist derzeit nicht verfügbar. Bitte später erneut versuchen.");
        return "recovery-error";
    }

    public record EmailRequest(@NotBlank @Email @Size(max = 254) String email,
                               @NotBlank @Size(max = 72) String password) {}
    public record ForgotRequest(@NotBlank @Size(max = 50) String username) {}
}
