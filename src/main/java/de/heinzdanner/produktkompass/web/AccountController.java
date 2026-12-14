package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.cart.CartSearchPreferences;
import de.heinzdanner.produktkompass.cart.CartTagCatalog;
import de.heinzdanner.produktkompass.retailer.RetailerShoppingListService;
import de.heinzdanner.produktkompass.user.AppUserRepository;
import de.heinzdanner.produktkompass.user.Role;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Personal profile page. Security forms post to the rate-limited routes in {@code AccountRecoveryController};
 * every action redirects to a fixed {@code /account} route. Only a read-only {@link AccountView} reaches the
 * template, never the entity with its password hash and tokens.
 */
@Controller
public class AccountController {

    private final AppUserRepository users;
    private final RetailerShoppingListService shoppingLists;
    private final CartSearchPreferences preferences;

    public AccountController(AppUserRepository users, RetailerShoppingListService shoppingLists,
                             CartSearchPreferences preferences) {
        this.users = users;
        this.shoppingLists = shoppingLists;
        this.preferences = preferences;
    }

    public record PreferenceView(String key, String name, String source) {}
    public record AccountView(String username, Role role, LocalDateTime createdAt) {}

    @GetMapping("/account")
    public String account(Principal principal, Model model) {
        String username = principal.getName();
        var user = users.findByUsername(username).orElseThrow();
        model.addAttribute("account", new AccountView(user.getUsername(), user.getRole(), user.getCreatedAt()));
        model.addAttribute("email", user.getRecoveryEmail());
        model.addAttribute("verified", user.isRecoveryEmailVerified());
        model.addAttribute("pendingEmail", user.getPendingRecoveryEmail());
        model.addAttribute("shoppingLists", shoppingLists.lists(username));

        var saved = preferences.loadResolved(username);
        model.addAttribute("preferredTags", describe(saved.selection().preferred(), saved.available()));
        model.addAttribute("excludedTags", describe(saved.selection().excluded(), saved.available()));
        return "account";
    }

    @PostMapping("/account/search-preferences/reset")
    public String resetSearchPreferences(Principal principal) {
        preferences.save(principal.getName(), List.of(), List.of());
        return "redirect:/account?preferencesReset";
    }

    private static List<PreferenceView> describe(List<String> keys, Map<String, CartTagCatalog.Tag> available) {
        return keys.stream().map(key -> {
            var tag = available.get(key);
            return new PreferenceView(key, tag.name(), tag.source());
        }).toList();
    }
}
