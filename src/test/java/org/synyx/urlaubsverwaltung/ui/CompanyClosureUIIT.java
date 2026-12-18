package org.synyx.urlaubsverwaltung.ui;

import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.session.config.SessionRepositoryCustomizer;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.synyx.urlaubsverwaltung.SingleTenantTestPostgreSQLContainer;
import org.synyx.urlaubsverwaltung.TestKeycloakContainer;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.ui.extension.UiIntegrationTest;
import org.synyx.urlaubsverwaltung.ui.extension.UiTest;
import org.synyx.urlaubsverwaltung.ui.pages.CompanyClosureFormPage;
import org.synyx.urlaubsverwaltung.ui.pages.CompanyClosureOverviewPage;
import org.synyx.urlaubsverwaltung.ui.pages.LoginPage;
import org.synyx.urlaubsverwaltung.ui.pages.OverviewPage;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static java.time.Month.JUNE;
import static java.util.Locale.GERMAN;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.scheduling.annotation.Scheduled.CRON_DISABLED;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@Testcontainers(parallel = true)
@SpringBootTest(webEnvironment = RANDOM_PORT)
@UiIntegrationTest
@UiTest
class CompanyClosureUIIT {

    @LocalServerPort
    private int port;

    @Container
    @ServiceConnection
    private static final SingleTenantTestPostgreSQLContainer postgre = new SingleTenantTestPostgreSQLContainer();
    @Container
    private static final TestKeycloakContainer keycloak = new TestKeycloakContainer();

    @DynamicPropertySource
    static void containerProperties(DynamicPropertyRegistry registry) {
        keycloak.configureSpringDataSource(registry);
    }

    @Autowired
    private PersonService personService;
    @Autowired
    private CompanyClosureService companyClosureService;

    @TestConfiguration
    static class TestSessionConfig {
        @Bean
        public SessionRepositoryCustomizer<JdbcIndexedSessionRepository> disableCleanupCustomizer() {
            // Force-set the cleanup cron to the official disabled macro programmatically
            return sessionRepository -> sessionRepository.setCleanupCron(CRON_DISABLED);
        }
    }

    @Test
    void ensureCancelLeadsToTheOverviewAfterInvalidSubmits(Page page) {

        loginAsOffice(page, "closure.cancel@example.org");

        final CompanyClosureOverviewPage overviewPage = new CompanyClosureOverviewPage(page);
        final CompanyClosureFormPage formPage = new CompanyClosureFormPage(page);

        overviewPage.open(port);
        overviewPage.clickCreate();
        page.waitForURL(CompanyClosureFormPage.newUrl(port));
        formPage.markDocument();

        formPage.save();
        assertThat(formPage.startDayError()).isVisible();
        assertThat(formPage.startMonthError()).isVisible();
        assertThat(page).hasURL(CompanyClosureFormPage.newUrl(port));

        formPage.start("31", "4");
        formPage.end("31", "4");
        formPage.save();
        assertThat(formPage.startError()).isVisible();
        assertThat(formPage.startDayError()).isHidden();
        assertThat(page).hasURL(CompanyClosureFormPage.newUrl(port));

        // the form has been rendered into the page instead of loading it again, with the datepicker still working
        assertThat(formPage.markedDocument()).hasJSProperty("sameDocument", true);
        assertThat(formPage.validFromDatepicker()).hasCount(1);
        assertThat(formPage.validFromFields()).hasCount(1);

        // one step back although the form has been submitted twice
        formPage.cancel();
        assertThat(page).hasURL(CompanyClosureOverviewPage.url(port));
        assertThat(page).hasTitle(Pattern.compile("^Betriebsruhe"));
    }

    @Test
    void ensureClosureDayIsCreatedAfterAnInvalidSubmit(Page page) {

        loginAsOffice(page, "closure.create@example.org");

        final CompanyClosureOverviewPage overviewPage = new CompanyClosureOverviewPage(page);
        final CompanyClosureFormPage formPage = new CompanyClosureFormPage(page);

        formPage.open(port);

        formPage.save();
        assertThat(formPage.startDayError()).isVisible();

        formPage.start("15", "5");
        formPage.end("15", "5");
        formPage.germanName("Brückentag");
        formPage.save();

        assertThat(page).hasURL(CompanyClosureOverviewPage.url(port));
        assertThat(page).hasTitle(Pattern.compile("^Betriebsruhe"));
        assertThat(overviewPage.closureDays()).containsText("Brückentag");
    }

    @Test
    void ensureClosureOfSeveralDaysIsCreatedForWholeDaysOnly(Page page) {

        loginAsOffice(page, "closure.period@example.org");

        final CompanyClosureOverviewPage overviewPage = new CompanyClosureOverviewPage(page);
        final CompanyClosureFormPage formPage = new CompanyClosureFormPage(page);

        formPage.open(port);
        formPage.start("23", "12");
        formPage.end("26", "12");
        formPage.germanName("Weihnachten");
        formPage.save();
        // overlaps christmas eve, the fields name the error of the whole period
        assertThat(formPage.periodError()).isVisible();
        assertThat(formPage.startDay()).hasAttribute("aria-describedby", Pattern.compile("\\bperiod-error\\b"));
        assertThat(formPage.startDay()).hasAttribute("aria-invalid", "true");

        formPage.start("3", "8");
        formPage.end("3", "8");
        assertThat(formPage.dayLength("vormittags")).isVisible();

        formPage.end("7", "8");
        assertThat(formPage.dayLength("vormittags")).isHidden();
        assertThat(formPage.dayLength("nachmittags")).isHidden();
        assertThat(formPage.dayLength("ganztägig")).isChecked();

        formPage.germanName("Sommerpause");
        formPage.save();

        assertThat(page).hasURL(CompanyClosureOverviewPage.url(port));
        assertThat(overviewPage.closureDays()).containsText("3. August – 7. August");
    }

    @Test
    void ensureClosureDayIsEditedAndCancelLeadsToTheOverviewAfterInvalidSubmits(Page page) {

        final Person office = loginAsOffice(page, "closure.edit@example.org");
        companyClosureService.createCompanyClosure(CompanyClosurePeriod.of(MonthDay.of(JUNE, 16)), Map.of(GERMAN, "Sommerfest"), FULL, LocalDate.now(), null, Set.of(), office);
        final Long id = companyClosureService.getCompanyClosureEntries().stream()
            .filter(entry -> entry.name(GERMAN).equals("Sommerfest"))
            .findFirst().orElseThrow().id();

        final CompanyClosureOverviewPage overviewPage = new CompanyClosureOverviewPage(page);
        final CompanyClosureFormPage formPage = new CompanyClosureFormPage(page);
        final String editUrl = CompanyClosureFormPage.editUrl(port, id);

        overviewPage.open(port);
        overviewPage.clickEdit("Sommerfest");
        page.waitForURL(editUrl);
        formPage.markDocument();

        formPage.germanName("");
        formPage.save();
        assertThat(formPage.namesError()).isVisible();
        assertThat(page).hasURL(editUrl);

        formPage.save();
        assertThat(formPage.namesError()).isVisible();
        assertThat(page).hasURL(editUrl);

        // the form has been rendered into the page instead of loading it again, with the datepicker still working
        assertThat(formPage.markedDocument()).hasJSProperty("sameDocument", true);
        assertThat(formPage.validFromDatepicker()).hasCount(1);
        assertThat(formPage.validFromFields()).hasCount(1);

        // one step back although the form has been submitted twice
        formPage.cancel();
        assertThat(page).hasURL(CompanyClosureOverviewPage.url(port));
        assertThat(overviewPage.closureDays()).containsText("Sommerfest");

        overviewPage.clickEdit("Sommerfest");
        page.waitForURL(editUrl);

        formPage.germanName("");
        formPage.save();
        assertThat(formPage.namesError()).isVisible();

        formPage.germanName("Betriebsausflug");
        formPage.save();

        assertThat(page).hasURL(CompanyClosureOverviewPage.url(port));
        assertThat(overviewPage.closureDays()).containsText("Betriebsausflug");
        assertThat(overviewPage.closureDays()).not().containsText("Sommerfest");
    }

    private Person loginAsOffice(Page page, String email) {
        final String userId = keycloak.createUser(email, "Olga", "Office", email, email);
        final Person office = personService.create(userId, "Olga", "Office", email, List.of(), List.of(USER, OFFICE));

        new LoginPage(page, port).login(new LoginPage.Credentials(office.getEmail(), office.getEmail()));
        page.waitForURL(OverviewPage.URL_PATTERN);

        return office;
    }
}
