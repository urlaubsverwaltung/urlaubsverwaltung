package org.synyx.urlaubsverwaltung.ui;

import com.microsoft.playwright.Page;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.session.config.SessionRepositoryCustomizer;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.synyx.urlaubsverwaltung.SingleTenantTestPostgreSQLContainer;
import org.synyx.urlaubsverwaltung.TestKeycloakContainer;
import org.synyx.urlaubsverwaltung.account.AccountInteractionService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.Role;
import org.synyx.urlaubsverwaltung.ui.extension.UiIntegrationTest;
import org.synyx.urlaubsverwaltung.ui.extension.UiTest;
import org.synyx.urlaubsverwaltung.ui.pages.LoginPage;
import org.synyx.urlaubsverwaltung.ui.pages.NavigationPage;
import org.synyx.urlaubsverwaltung.ui.pages.OverviewPage;
import org.synyx.urlaubsverwaltung.ui.pages.SickNoteDetailPage;
import org.synyx.urlaubsverwaltung.ui.pages.SickNoteExtensionPage;
import org.synyx.urlaubsverwaltung.ui.pages.SickNoteFormPage;
import org.synyx.urlaubsverwaltung.ui.pages.SickNoteOverviewPage;
import org.synyx.urlaubsverwaltung.ui.pages.settings.SettingsAbsencesPage;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeWriteService;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static java.math.BigDecimal.TEN;
import static java.math.BigDecimal.ZERO;
import static java.time.DayOfWeek.FRIDAY;
import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static java.time.DayOfWeek.THURSDAY;
import static java.time.DayOfWeek.TUESDAY;
import static java.time.DayOfWeek.WEDNESDAY;
import static java.time.Month.APRIL;
import static java.time.Month.DECEMBER;
import static java.time.Month.FEBRUARY;
import static java.time.Month.JANUARY;
import static java.time.Month.MARCH;
import static java.time.Month.MAY;
import static java.util.Locale.GERMAN;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.util.StringUtils.trimAllWhitespace;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@Testcontainers(parallel = true)
@SpringBootTest(webEnvironment = RANDOM_PORT, properties = {"spring.main.allow-bean-definition-overriding=true"})
@UiIntegrationTest
@UiTest
class SickNoteUIIT {

    @TestConfiguration
    static class Configuration {
        @Bean
        @Primary
        public Clock clock() {
            // use a fixed clock to avoid weekends or public holidays while creating sick notes.
            // 2022-02-07 is a monday, therefore the friday before is the last work day of a person
            // that does not work on weekends.
            return Clock.fixed(Instant.parse("2022-02-07T00:00:00.00Z"), ZoneId.systemDefault());
        }

        @Bean
        public SessionRepositoryCustomizer<JdbcIndexedSessionRepository> disableCleanupCustomizer() {
            // Force-set the cleanup cron to the official disabled macro programmatically
            return sessionRepository -> sessionRepository.setCleanupCron(Scheduled.CRON_DISABLED);
        }
    }

    private static final List<Integer> EVERY_DAY_OF_WEEK =
        Stream.of(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY).map(DayOfWeek::getValue).toList();
    private static final List<Integer> MONDAY_TO_FRIDAY =
        Stream.of(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY).map(DayOfWeek::getValue).toList();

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
    @Autowired
    private WorkingTimeWriteService workingTimeWriteService;
    @Autowired
    private MessageSource messageSource;
    @Autowired
    private Clock clock;

    @Test
    void ensureSickNote(Page page) {
        final LoginPage loginPage = new LoginPage(page, port);
        final NavigationPage navigationPage = new NavigationPage(page);

        final Person person = createPerson("Alfred", "Pennyworth", List.of(USER, OFFICE));
        login(loginPage, person);

        sickNote(page, person, LocalDate.of(2022, FEBRUARY, 23));
        sickNoteWithIncapacityCertificate(page, person);
        childSickNote(page, person);
        childSickNoteWithIncapacityCertificate(page, person);
        sickNoteStatisticListView(page, person);

        navigationPage.logout();
    }

    @Test
    void ensureUserCanExtendSickNote(Page page) {
        final LoginPage loginPage = new LoginPage(page, port);
        final NavigationPage navigationPage = new NavigationPage(page);

        final Person office = createPerson("Alfred-2", "Pennyworth-2", List.of(USER, OFFICE));
        final Person user = createPerson("Dick", "Grayson", List.of(USER));

        // Login office
        login(loginPage, office);
        navigationPage.settingsMenu.clickAbsence();
        enableUserSickNoteCreation(page, true);
        navigationPage.logout();

        // Login user
        login(loginPage, user);

        final LocalDate startDate = LocalDate.now(clock).minusDays(1);
        sickNote(page, user, startDate);
        sickNoteExtension(page, user, startDate, LocalDate.now(clock));

        navigationPage.logout();
    }

    @Test
    void ensureUserCanExtendSickNoteAfterTheWeekendAndWhileItIsRunning(Page page) {
        final LoginPage loginPage = new LoginPage(page, port);
        final NavigationPage navigationPage = new NavigationPage(page);

        final Person office = createPerson("Barbara", "Gordon", List.of(USER, OFFICE));
        // does not work on weekends, therefore the friday is the last work day before the monday
        final Person user = createPerson("Jason", "Todd", List.of(USER), MONDAY_TO_FRIDAY);

        // 2022-02-07 is a monday
        final LocalDate monday = LocalDate.now(clock);
        final LocalDate friday = monday.minusDays(3);
        final LocalDate mondayNextWeek = monday.plusDays(7);

        login(loginPage, office);
        navigationPage.settingsMenu.clickAbsence();
        enableUserSickNoteCreation(page, true);
        navigationPage.logout();

        login(loginPage, user);
        createSickNote(page, user, friday);

        // the weekend does not interrupt the sick note of the last work day, extending it is offered on monday
        extendSickNoteByOneWorkday(page, friday, monday);
        // a quick selection re-renders the page, the datepicker of the custom date has to survive that
        picksACustomDateAfterAQuickSelection(page, friday, monday.plusDays(1), monday.plusDays(3));
        // and the extension may go beyond the end of this week
        extendSickNoteToCustomDate(page, friday, mondayNextWeek);
        // the still running sick note is the one to extend, dates up to its end are no extension and not offered
        showsExtensionOfRunningSickNote(page, mondayNextWeek.plusDays(1));
        navigationPage.logout();

        // office creates a sick note for the user instead of extending one of its own
        login(loginPage, office);
        // navigating before the login has landed aborts the login request
        page.waitForURL(OverviewPage.URL_PATTERN);
        addSickNoteForAnotherPerson(page, user);

        // without the permission to hand in sick notes there is no way to the extension page at all
        navigationPage.settingsMenu.clickAbsence();
        enableUserSickNoteCreation(page, false);
        navigationPage.logout();

        login(loginPage, user);
        navigationPage.quickAdd.showsNoCreateSickNoteLink();
        navigationPage.logout();
    }

    private void extendSickNoteByOneWorkday(Page page, LocalDate startDate, LocalDate nextEndDate) {
        final NavigationPage navigationPage = new NavigationPage(page);
        final SickNoteExtensionPage sickNoteExtensionPage = new SickNoteExtensionPage(page, messageSource, GERMAN);

        navigationPage.quickAdd.clickCreateNewSickNote();
        sickNoteExtensionPage.waitForVisible();

        sickNoteExtensionPage.clickPlusOneWorkday();
        submitExtension(page, sickNoteExtensionPage, startDate, nextEndDate);
    }

    /**
     * Uses a quick selection first and picks a date in the datepicker afterwards, without handing the
     * extension in. See <a href="https://github.com/urlaubsverwaltung/urlaubsverwaltung/issues/6489">#6489</a>.
     *
     * @param quickEndDate end date the quick selection of one work day results in
     * @param customEndDate date to pick in the datepicker afterwards, in the same month
     */
    private void picksACustomDateAfterAQuickSelection(Page page, LocalDate startDate, LocalDate quickEndDate, LocalDate customEndDate) {
        final NavigationPage navigationPage = new NavigationPage(page);
        final SickNoteExtensionPage sickNoteExtensionPage = new SickNoteExtensionPage(page, messageSource, GERMAN);

        navigationPage.quickAdd.clickCreateNewSickNote();
        sickNoteExtensionPage.waitForVisible();

        sickNoteExtensionPage.clickPlusOneWorkday();
        sickNoteExtensionPage.showsExtensionPreview(startDate, quickEndDate);

        sickNoteExtensionPage.pickCustomNextEndDate(customEndDate);
        sickNoteExtensionPage.showsCustomNextEndDate(customEndDate);
        sickNoteExtensionPage.showsExtensionPreview(startDate, customEndDate);
    }

    private void extendSickNoteToCustomDate(Page page, LocalDate startDate, LocalDate nextEndDate) {
        final NavigationPage navigationPage = new NavigationPage(page);
        final SickNoteExtensionPage sickNoteExtensionPage = new SickNoteExtensionPage(page, messageSource, GERMAN);

        navigationPage.quickAdd.clickCreateNewSickNote();
        sickNoteExtensionPage.waitForVisible();

        sickNoteExtensionPage.setCustomNextEndDate(nextEndDate);
        sickNoteExtensionPage.showsExtensionPreview(startDate, nextEndDate);
        // asking for the preview of the very same date again is no reason to fail, see #6489
        sickNoteExtensionPage.clickCustomDatePreview();
        submitExtension(page, sickNoteExtensionPage, startDate, nextEndDate);
    }

    private void submitExtension(Page page, SickNoteExtensionPage sickNoteExtensionPage, LocalDate startDate, LocalDate nextEndDate) {
        final SickNoteDetailPage sickNoteDetailPage = new SickNoteDetailPage(page, messageSource, GERMAN);

        sickNoteExtensionPage.showsExtensionPreview(startDate, nextEndDate);
        sickNoteExtensionPage.submit();

        // the sick note has been handed in by the user and not been accepted yet, therefore it is edited right away
        sickNoteDetailPage.waitForVisible();
        sickNoteDetailPage.showsSickNoteDateFrom(startDate);
        sickNoteDetailPage.showsSickNoteDateTo(nextEndDate);
    }

    private void showsExtensionOfRunningSickNote(Page page, LocalDate earliestNextEndDate) {
        final NavigationPage navigationPage = new NavigationPage(page);
        final SickNoteExtensionPage sickNoteExtensionPage = new SickNoteExtensionPage(page, messageSource, GERMAN);

        navigationPage.quickAdd.clickCreateNewSickNote();
        sickNoteExtensionPage.waitForVisible();

        sickNoteExtensionPage.showsNoEndOfWeekOption();
        sickNoteExtensionPage.showsEarliestSelectableNextEndDate(earliestNextEndDate);
    }

    private void addSickNoteForAnotherPerson(Page page, Person person) {
        final OverviewPage overviewPage = new OverviewPage(page, messageSource, GERMAN);
        final SickNoteFormPage sickNotePage = new SickNoteFormPage(page);

        page.navigate("http://localhost:" + port + "/web/person/" + person.getId() + "/overview");
        overviewPage.clickAddSickNote();

        sickNotePage.waitForVisible();
        sickNotePage.personSelected(person.getNiceName());
    }

    private void enableUserSickNoteCreation(Page page, boolean enable) {
        final SettingsAbsencesPage settingsAbsencesPage = new SettingsAbsencesPage(page);

        if (enable) {
            settingsAbsencesPage.clickUserSubmitSickNotesAllowed();
        } else {
            settingsAbsencesPage.clickUserToSubmitSickNotesForbidden();
        }

        settingsAbsencesPage.submitAndWaitForPageRefresh();
    }

    private void login(LoginPage loginPage, Person person) {
        loginPage.login(new LoginPage.Credentials(person.getEmail(), person.getEmail()));
    }

    private void sickNote(Page page, Person person, LocalDate startDate) {

        createSickNote(page, person, startDate);

        final SickNoteDetailPage sickNoteDetailPage = new SickNoteDetailPage(page, messageSource, GERMAN);
        sickNoteDetailPage.showsSickNoteForPerson(person.getNiceName());
        sickNoteDetailPage.showsSickNoteDateFrom(startDate);
        sickNoteDetailPage.showsNoIncapacityCertificate();
    }

    private void createSickNote(Page page, Person person, LocalDate startDate) {
        final NavigationPage navigationPage = new NavigationPage(page);
        final SickNoteFormPage sickNotePage = new SickNoteFormPage(page);
        final SickNoteDetailPage sickNoteDetailPage = new SickNoteDetailPage(page, messageSource, GERMAN);

        navigationPage.quickAdd.clickCreateNewSickNote();
        sickNotePage.waitForVisible();

        if (person.hasRole(OFFICE)) {
            sickNotePage.personSelected(person.getNiceName());
        }
        sickNotePage.typeSickNoteSelected();
        sickNotePage.dayTypeFullSelected();

        sickNotePage.startDate(startDate);
        sickNotePage.showsToDate(startDate);

        sickNotePage.submit();
        sickNoteDetailPage.waitForVisible();
    }

    private void sickNoteExtension(Page page, Person person, LocalDate startDate, LocalDate nextEndDate) {
        final NavigationPage navigationPage = new NavigationPage(page);
        final SickNoteExtensionPage sickNoteExtensionPage = new SickNoteExtensionPage(page, messageSource, GERMAN);
        final SickNoteDetailPage sickNoteDetailPage = new SickNoteDetailPage(page, messageSource, GERMAN);

        navigationPage.quickAdd.clickCreateNewSickNote();
        sickNoteExtensionPage.waitForVisible();

        sickNoteExtensionPage.setCustomNextEndDate(nextEndDate);

        sickNoteExtensionPage.showsExtensionPreview(startDate, nextEndDate);
        sickNoteExtensionPage.submit();

        sickNoteDetailPage.waitForVisible();

        // no extension hint shown since sick note has not been accepted yet (sick note has been edited right away)
        sickNoteDetailPage.showsSickNoteForPerson(person.getNiceName());
        sickNoteDetailPage.showsSickNoteDateFrom(startDate);
    }

    private void sickNoteWithIncapacityCertificate(Page page, Person person) {
        final NavigationPage navigationPage = new NavigationPage(page);
        final SickNoteFormPage sickNotePage = new SickNoteFormPage(page);
        final SickNoteDetailPage sickNoteDetailPage = new SickNoteDetailPage(page, messageSource, GERMAN);

        navigationPage.quickAdd.clickCreateNewSickNote();
        sickNotePage.waitForVisible();

        sickNotePage.personSelected(person.getNiceName());
        sickNotePage.typeSickNoteSelected();
        sickNotePage.dayTypeFullSelected();

        sickNotePage.startDate(LocalDate.of(2022, MARCH, 10));
        sickNotePage.toDate(LocalDate.of(2022, MARCH, 11));

        sickNotePage.aubStartDate(LocalDate.of(2022, MARCH, 11));
        sickNotePage.showsAubToDate(LocalDate.of(2022, MARCH, 11));

        sickNotePage.submit();
        sickNoteDetailPage.waitForVisible();

        sickNoteDetailPage.showsSickNoteForPerson(person.getNiceName());
        sickNoteDetailPage.showsSickNoteDateFrom(LocalDate.of(2022, MARCH, 10));
        sickNoteDetailPage.showsSickNoteDateTo(LocalDate.of(2022, MARCH, 11));
        sickNoteDetailPage.showsSickNoteAubDateFrom(LocalDate.of(2022, MARCH, 11));
        sickNoteDetailPage.showsSickNoteAubDateTo(LocalDate.of(2022, MARCH, 11));
    }

    private void childSickNote(Page page, Person person) {
        final NavigationPage navigationPage = new NavigationPage(page);
        final SickNoteFormPage sickNotePage = new SickNoteFormPage(page);
        final SickNoteDetailPage sickNoteDetailPage = new SickNoteDetailPage(page, messageSource, GERMAN);

        navigationPage.quickAdd.clickCreateNewSickNote();
        sickNotePage.waitForVisible();

        sickNotePage.personSelected(person.getNiceName());
        sickNotePage.typeSickNoteSelected();
        sickNotePage.dayTypeFullSelected();

        sickNotePage.selectTypeChildSickNote();
        sickNotePage.startDate(LocalDate.of(2022, APRIL, 11));
        sickNotePage.toDate(LocalDate.of(2022, APRIL, 12));

        sickNotePage.submit();
        sickNoteDetailPage.waitForVisible();

        sickNoteDetailPage.showsChildSickNoteForPerson(person.getNiceName());
        sickNoteDetailPage.showsSickNoteDateFrom(LocalDate.of(2022, APRIL, 11));
        sickNoteDetailPage.showsSickNoteDateTo(LocalDate.of(2022, APRIL, 12));
        sickNoteDetailPage.showsNoIncapacityCertificate();
    }

    private void childSickNoteWithIncapacityCertificate(Page page, Person person) {
        final NavigationPage navigationPage = new NavigationPage(page);
        final SickNoteFormPage sickNotePage = new SickNoteFormPage(page);
        final SickNoteDetailPage sickNoteDetailPage = new SickNoteDetailPage(page, messageSource, GERMAN);

        navigationPage.quickAdd.clickCreateNewSickNote();
        sickNotePage.waitForVisible();

        sickNotePage.personSelected(person.getNiceName());
        sickNotePage.typeSickNoteSelected();
        sickNotePage.dayTypeFullSelected();

        sickNotePage.selectTypeChildSickNote();
        sickNotePage.startDate(LocalDate.of(2022, MAY, 10));
        sickNotePage.toDate(LocalDate.of(2022, MAY, 11));

        sickNotePage.aubStartDate(LocalDate.of(2022, MAY, 11));
        sickNotePage.showsAubToDate(LocalDate.of(2022, MAY, 11));

        sickNotePage.submit();
        sickNoteDetailPage.waitForVisible();

        sickNoteDetailPage.showsChildSickNoteForPerson(person.getNiceName());
        sickNoteDetailPage.showsSickNoteDateFrom(LocalDate.of(2022, MAY, 10));
        sickNoteDetailPage.showsSickNoteDateTo(LocalDate.of(2022, MAY, 11));
        sickNoteDetailPage.showsSickNoteAubDateFrom(LocalDate.of(2022, MAY, 11));
        sickNoteDetailPage.showsSickNoteAubDateTo(LocalDate.of(2022, MAY, 11));
    }

    private void sickNoteStatisticListView(Page page, Person person) {

        final NavigationPage navigationPage = new NavigationPage(page);
        final SickNoteOverviewPage sickNoteOverviewPage = new SickNoteOverviewPage(page, messageSource, GERMAN);

        navigationPage.clickSickNotes();
        sickNoteOverviewPage.waitForVisible();

        sickNoteOverviewPage.showsSickNoteStatistic(person.getFirstName(), person.getLastName(), 3, 1);
        sickNoteOverviewPage.showsChildSickNoteStatistic(person.getFirstName(), person.getLastName(), 4, 1);

        // the period datepickers survive choosing the BEM filter
        page.selectOption("#filter-select", "true");
        page.waitForURL(url -> url.contains("bem=true"));
        page.locator("[popovertarget=period-popover]").click();
        assertThat(page.locator("duet-date-picker.hydrated[name=from]")).isVisible();
    }

    private Person createPerson(String firstName, String lastName, List<Role> roles) {
        return createPerson(firstName, lastName, roles, EVERY_DAY_OF_WEEK);
    }

    private Person createPerson(String firstName, String lastName, List<Role> roles, List<Integer> workingDays) {

        final String email = "%s.%s@example.org".formatted(trimAllWhitespace(firstName), trimAllWhitespace(lastName)).toLowerCase();
        final Optional<Person> personByMailAddress = personService.getPersonByMailAddress(email);
        if (personByMailAddress.isPresent()) {
            return personByMailAddress.get();
        }

        final String userId = keycloak.createUser(email, firstName, lastName, email, email);
        final Person savedPerson = personService.create(userId, firstName, lastName, email, List.of(), roles);

        final LocalDate validFrom = LocalDate.of(2022, JANUARY, 1);
        workingTimeWriteService.touch(workingDays, validFrom, savedPerson);

        final LocalDate firstDayOfYear = LocalDate.of(2022, JANUARY, 1);
        final LocalDate lastDayOfYear = LocalDate.of(2022, DECEMBER, 31);
        final LocalDate expiryDate = LocalDate.of(2022, APRIL, 1);
        accountInteractionService.updateOrCreateHolidaysAccount(savedPerson, firstDayOfYear, lastDayOfYear, true, expiryDate, TEN, TEN, TEN, ZERO, null);
        accountInteractionService.updateOrCreateHolidaysAccount(savedPerson, firstDayOfYear.plusYears(1), lastDayOfYear.plusYears(1), true, expiryDate.plusYears(1), TEN, TEN, TEN, ZERO, null);

        return savedPerson;
    }
}
