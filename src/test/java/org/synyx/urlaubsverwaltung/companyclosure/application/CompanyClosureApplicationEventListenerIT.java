package org.synyx.urlaubsverwaltung.companyclosure.application;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationInteractionService;
import org.synyx.urlaubsverwaltung.application.application.ApplicationService;
import org.synyx.urlaubsverwaltung.application.application.ApplicationStatus;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.PersonUpdate;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNote;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteService;
import org.synyx.urlaubsverwaltung.sicknote.sicknotetype.SickNoteTypeService;
import org.synyx.urlaubsverwaltung.person.Role;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeWriteService;

import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.lang.invoke.MethodHandles.lookup;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.SUNDAY;
import static java.time.Month.AUGUST;
import static java.time.Month.DECEMBER;
import static java.time.Month.MARCH;
import static org.synyx.urlaubsverwaltung.TestDataCreator.createSickNote;
import static java.util.Locale.GERMAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.slf4j.LoggerFactory.getLogger;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.ALLOWED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.CANCELLED;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

/**
 * Triggers of the sync that run through the real event listeners.
 */
@SpringBootTest
@Transactional
class CompanyClosureApplicationEventListenerIT extends SingleTenantTestContainersBase {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    // measured: 24 statements for a sync that changes nothing, for 10 as for 50 persons, one of them locks the closures
    private static final long MAX_STATEMENTS_OF_UNCHANGED_SYNC = 24;

    private static final CompanyClosurePeriod SUMMER = new CompanyClosurePeriod(MonthDay.of(AUGUST, 10), MonthDay.of(AUGUST, 14));
    private static final Year CURRENT_YEAR = Year.now();
    private static final LocalDate JANUARY_FIRST = CURRENT_YEAR.atDay(1);

    @Autowired
    private CompanyClosureApplicationService sut;
    @Autowired
    private CompanyClosureService companyClosureService;
    @Autowired
    private PersonService personService;
    @Autowired
    private ApplicationService applicationService;
    @Autowired
    private SickNoteService sickNoteService;
    @Autowired
    private SickNoteTypeService sickNoteTypeService;
    @Autowired
    private VacationTypeService vacationTypeService;
    @Autowired
    private WorkingTimeWriteService workingTimeWriteService;
    @Autowired
    private EntityManager entityManager;

    @Test
    void deletingAPersonWithClosureApplicationsAndSickNote() {
        final Person office = createPerson("office", List.of(USER, OFFICE));
        final Person anne = createPerson("anne", List.of(USER));
        workingTimeWriteService.touch(List.of(1, 2, 3, 4, 5), JANUARY_FIRST, anne);
        final Long closureId = createSummerClosure(office);
        sut.syncEntry(closureId, office, JANUARY_FIRST);
        assertThat(linkedApplications(closureId, anne)).isNotEmpty();
        final SickNote sickNote = createSickNote(anne, LocalDate.of(CURRENT_YEAR.getValue(), MARCH, 2), LocalDate.of(CURRENT_YEAR.getValue(), MARCH, 3), FULL);
        sickNoteService.save(SickNote.builder(sickNote).sickNoteType(sickNoteTypeService.getSickNoteTypes().getFirst()).build());

        personService.delete(anne.getIdAsPersonId(), office.getIdAsPersonId());
        entityManager.flush();

        assertThat(personService.getPersonByID(anne.getId())).isEmpty();
    }

    @Test
    void createdPersonGetsApplications() {
        final Person office = createPerson("office", List.of(USER, OFFICE));
        final Long closureId = createSummerClosure(office);

        final Person anne = createPerson("anne", List.of(USER));

        assertThat(linkedApplications(closureId, anne)).isNotEmpty();
    }

    @Test
    void reactivatedPersonGetsApplications() {
        final Person office = createPerson("office", List.of(USER, OFFICE));
        final Person anne = createPerson("anne", List.of());
        final Long closureId = createSummerClosure(office);
        assertThat(linkedApplications(closureId, anne)).isEmpty();

        personService.update(anne.getIdAsPersonId(), PersonUpdate.ofPermissions(List.of(USER)));

        assertThat(linkedApplications(closureId, anne)).isNotEmpty();
    }

    private Person createPerson(String username, List<Role> roles) {
        return personService.create(username, "Muster", username, username + "@example.org", List.of(), roles);
    }

    private Long createSummerClosure(Person office) {
        final Long companyVacationId = vacationTypeService.getAllVacationTypes().stream()
            .filter(VacationType::isCompanyVacation)
            .map(VacationType::getId)
            .findFirst()
            .orElseThrow();
        return companyClosureService.createCompanyClosure(SUMMER, Map.of(GERMAN, "Sommerpause"), FULL, CURRENT_YEAR.atDay(1), companyVacationId, office);
    }

    private List<Application> linkedApplications(Long closureId, Person person) {
        entityManager.flush();
        return applicationService.getForStatesAndPerson(List.of(ALLOWED), List.of(person), JANUARY_FIRST, CURRENT_YEAR.plusYears(1).atMonth(DECEMBER).atEndOfMonth()).stream()
            .filter(application -> closureId.equals(application.getCompanyClosureId()))
            .toList();
    }
}
