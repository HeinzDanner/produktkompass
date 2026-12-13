package de.heinzdanner.produktkompass.web;

import de.heinzdanner.produktkompass.product.BatchResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Flash messages after saving an admin table page (OFF labels, OFF category mappings). */
final class AdminBatchMessages {
    private AdminBatchMessages() {
    }

    static void flash(BatchResult result, RedirectAttributes redirect) {
        if (result.saved() > 0) {
            redirect.addFlashAttribute("adminSuccess", result.saved() == 1
                    ? "1 Änderung gespeichert." : result.saved() + " Änderungen gespeichert.");
        } else if (result.conflicts() == 0) {
            redirect.addFlashAttribute("adminSuccess", "Keine Änderungen.");
        }
        if (result.conflicts() > 0) {
            redirect.addFlashAttribute("adminError", result.conflicts() == 1
                    ? "1 Zeile wurde inzwischen von jemand anderem geändert und nicht gespeichert."
                    : result.conflicts() + " Zeilen wurden inzwischen von jemand anderem geändert und nicht gespeichert.");
        }
    }
}
