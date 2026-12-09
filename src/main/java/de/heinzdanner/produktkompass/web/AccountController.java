package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.cart.CartSearchPreferences;
import de.heinzdanner.produktkompass.cart.CartTagCatalog;
import de.heinzdanner.produktkompass.retailer.RetailerShoppingListService;
import de.heinzdanner.produktkompass.user.AppUserRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.List;
import java.util.Map;

/**
 * Personal profile page. The e-mail form still posts to {@code /account/security/email}
 * (rate limited, password confirmation); every action here redirects to the fixed {@code /account} route.
 */
@Controller
public class AccountController {

    private final AppUserRepository users;
    private final RetailerShoppingListService shoppingLists;
    private final CartSearchPreferences preferences;
    private final CartTagCatalog tagCatalog;

    public AccountController(AppUserRepository users, RetailerShoppingListService shoppingLists,
                             CartSearchPreferences preferences, CartTagCatalog tagCatalog) {
        this.users = users;
        this.shoppingLists = shoppingLists;
        this.preferences = preferences;
        this.tagCatalog = tagCatalog;
    }

    public record PreferenceView(String key, String name, String source) {}

    @GetMapping("/account")
    public String account(Principal principal, Model model) {
        String username = principal.getName();
        var user = users.findByUsername(username).orElseThrow();
        model.addAttribute("account", user);
        model.addAttribute("email", user.getRecoveryEmail());
        model.addAttribute("verified", user.isRecoveryEmailVerified());
        model.addAttribute("shoppingLists", shoppingLists.lists(username));

        var saved = preferences.load(username);
        Map<String, CartTagCatalog.Tag> available = availableTags(username, saved);
        model.addAttribute("preferredTags", describe(saved.preferred(), available));
        model.addAttribute("excludedTags", describe(saved.excluded(), available));
        return "account";
    }

    @PostMapping("/account/search-preferences/reset")
    public String resetSearchPreferences(Principal principal) {
        preferences.save(principal.getName(), List.of(), List.of());
        return "redirect:/account?preferencesReset";
    }

    private Map<String, CartTagCatalog.Tag> availableTags(String username, CartSearchPreferences.Selection saved) {
        try {
            return tagCatalog.resolve(username, saved.preferred(), saved.excluded(), false).available();
        } catch (ResponseStatusException exception) {
            // Stale stored keys must not block the profile page; they are shown by key and can be reset.
            return tagCatalog.resolve(username, List.of(), List.of(), false).available();
        }
    }

    private static List<PreferenceView> describe(List<String> keys, Map<String, CartTagCatalog.Tag> available) {
        return keys.stream().map(key -> {
            var tag = available.get(key);
            return tag == null ? new PreferenceView(key, key, "Unbekannt")
                    : new PreferenceView(key, tag.name(), tag.source());
        }).toList();
    }
}
