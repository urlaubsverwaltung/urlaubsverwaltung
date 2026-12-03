package org.synyx.urlaubsverwaltung.ui;

import com.microsoft.playwright.Locator;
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
import org.synyx.urlaubsverwaltung.account.AccountInteractionService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.ui.extension.UiIntegrationTest;
import org.synyx.urlaubsverwaltung.ui.extension.UiTest;
import org.synyx.urlaubsverwaltung.ui.pages.CompanyClosureFormPage;
import org.synyx.urlaubsverwaltung.ui.pages.CompanyClosureOverviewPage;
import org.synyx.urlaubsverwaltung.ui.pages.LoginPage;
import org.synyx.urlaubsverwaltung.ui.pages.NavigationPage;
import org.synyx.urlaubsverwaltung.ui.pages.OverviewPage;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.scheduling.annotation.Scheduled.CRON_DISABLED;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@Testcontainers(parallel = true)
@SpringBootTest(webEnvironment = RANDOM_PORT)
@UiIntegrationTest
@UiTest
class CompanyVacationUIIT {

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
    private AccountInteractionService accountInteractionService;

    @Test
    void officeCreatesCompanyVacationAndPersonSeesApplication(Page page) {

        // a week in the spring of next year, no overlap with the closures of the other ITs
        final Year nextYear = Year.now().plusYears(1);
        final LocalDate firstDay = nextYear.atDay(1);
        final String email = "closure.vacation.person@example.org";
        final String userId = keycloak.createUser(email, "Paula", "Person", email, email);
        final Person person = personService.create(userId, "Paula", "Person", email, List.of(), List.of(USER));
        final BigDecimal ten = BigDecimal.TEN;
        accountInteractionService.updateOrCreateHolidaysAccount(person, firstDay, firstDay.withMonth(12).withDayOfMonth(31), false, null, ten, ten, ten, BigDecimal.ZERO, null);

        loginAsOffice(page, "closure.vacation@example.org");

        final CompanyClosureOverviewPage overviewPage = new CompanyClosureOverviewPage(page);
        final CompanyClosureFormPage formPage = new CompanyClosureFormPage(page);

        formPage.open(port);
        formPage.start("12", "4");
        formPage.end("14", "4");
        formPage.germanName("Betriebsurlaub Frühjahr");
        formPage.vacationType("Betriebsurlaub");
        formPage.save();

        // other persons of the shared database may lack days, the hint is not what this test is about
        page.locator(".company-closure-list").or(formPage.saveAnywayButton()).waitFor();
        if (formPage.saveAnywayButton().isVisible()) {
            formPage.saveAnywayButton().click();
        }

        assertThat(page).hasURL(CompanyClosureOverviewPage.url(port));
        assertThat(overviewPage.closureDays()).containsText("Betriebsurlaub Frühjahr");

        new NavigationPage(page).logout();
        new LoginPage(page, port).login(new LoginPage.Credentials(email, email));
        page.waitForURL(OverviewPage.URL_PATTERN);

        page.navigate("http://localhost:%d/web/person/%d/overview?year=%d".formatted(port, person.getId(), nextYear.getValue()));
        final Locator application = page.locator("tr").filter(new Locator.FilterOptions().setHasText("Betriebsurlaub")).first();
        assertThat(application).isVisible();
        assertThat(application.locator("a[href*='action=cancel']")).hasCount(0);
    }

    private Person loginAsOffice(Page page, String email) {
        final String userId = keycloak.createUser(email, "Olga", "Office", email, email);
        final Person office = personService.create(userId, "Olga", "Office", email, List.of(), List.of(USER, OFFICE));

        new LoginPage(page, port).login(new LoginPage.Credentials(office.getEmail(), office.getEmail()));
        page.waitForURL(OverviewPage.URL_PATTERN);

        return office;
    }
}
