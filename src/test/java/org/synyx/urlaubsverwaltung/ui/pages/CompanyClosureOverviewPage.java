package org.synyx.urlaubsverwaltung.ui.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import static com.microsoft.playwright.options.AriaRole.LINK;

public class CompanyClosureOverviewPage {

    private final Page page;

    public CompanyClosureOverviewPage(Page page) {
        this.page = page;
    }

    public static String url(int port) {
        return "http://localhost:%d/web/company-closure".formatted(port);
    }

    public void open(int port) {
        page.navigate(url(port));
    }

    public void clickCreate() {
        page.getByRole(LINK, new Page.GetByRoleOptions().setName("Neue Betriebsruhe")).click();
    }

    /**
     * @param name name of the closure as the timeline shows it, a link to its form at each of its days named with the
     *             name and the hidden text of its pencil
     */
    public void clickEdit(String name) {
        closureDays()
            .getByRole(LINK, new Locator.GetByRoleOptions().setName(name + " Bearbeiten").setExact(true))
            .first()
            .click();
    }

    public Locator closureDays() {
        return page.locator(".company-closure-timeline");
    }
}
