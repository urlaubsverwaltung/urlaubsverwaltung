package org.synyx.urlaubsverwaltung.ui.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.SelectOption;

import static com.microsoft.playwright.options.AriaRole.BUTTON;
import static com.microsoft.playwright.options.AriaRole.RADIO;

public class CompanyClosureFormPage {

    private final Page page;

    public CompanyClosureFormPage(Page page) {
        this.page = page;
    }

    public static String newUrl(int port) {
        return "http://localhost:%d/web/company-closure/new".formatted(port);
    }

    public static String editUrl(int port, Long id) {
        return "http://localhost:%d/web/company-closure/%d/edit".formatted(port, id);
    }

    public void open(int port) {
        page.navigate(newUrl(port));
    }

    public void start(String day, String month) {
        page.locator("[data-test-id=company-closure-start-day]").fill(day);
        page.locator("[data-test-id=company-closure-start-month]").fill(month);
    }

    public void end(String day, String month) {
        page.locator("[data-test-id=company-closure-end-day]").fill(day);
        page.locator("[data-test-id=company-closure-end-month]").fill(month);
    }

    /**
     * @param dayLength the label of the option, e.g. "vormittags"
     */
    public Locator dayLength(String dayLength) {
        return page.getByRole(RADIO, new Page.GetByRoleOptions().setName(dayLength).setExact(true));
    }

    public void germanName(String name) {
        page.locator("[data-test-id=company-closure-name-de]").fill(name);
    }

    /**
     * @param label the label of the option, e.g. "Betriebsurlaub"
     */
    public void vacationType(String label) {
        page.getByLabel("Abwesenheitsart").selectOption(new SelectOption().setLabel(label));
    }

    public Locator impact() {
        return page.locator("#company-closure-impact");
    }

    public void showEntriesWithEnoughDays() {
        impact().locator("summary").click();
    }

    public void save() {
        page.getByRole(BUTTON, new Page.GetByRoleOptions().setName("Speichern")).click();
    }

    public void cancel() {
        page.getByRole(BUTTON, new Page.GetByRoleOptions().setName("Abbrechen")).click();
    }

    public Locator startDayError() {
        return page.locator("#period-start-day-error");
    }

    public Locator startMonthError() {
        return page.locator("#period-start-month-error");
    }

    public Locator namesError() {
        return page.locator("#names-error");
    }

    public Locator periodError() {
        return page.locator("#period-error");
    }

    public Locator startDay() {
        return page.locator("[data-test-id=company-closure-start-day]");
    }

    public Locator startError() {
        return page.locator("#period-start-error");
    }

    /**
     * @return the datepickers of "valid from" that are ready to use
     */
    public Locator validFromDatepicker() {
        return page.locator("duet-date-picker.hydrated[name=validFrom]");
    }

    /**
     * @return the fields submitted as "valid from", more than one would submit a stale date
     */
    public Locator validFromFields() {
        return page.locator("input[name=validFrom]");
    }

    /**
     * Marks the current document. The mark is gone as soon as the browser loads a page instead of rendering
     * the response into the current one.
     */
    public void markDocument() {
        page.evaluate("() => { document.documentElement.sameDocument = true; }");
    }

    public Locator markedDocument() {
        return page.locator("html");
    }
}
