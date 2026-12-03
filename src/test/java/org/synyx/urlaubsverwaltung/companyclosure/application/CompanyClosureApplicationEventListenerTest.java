package org.synyx.urlaubsverwaltung.companyclosure.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationCancelledEvent;
import org.synyx.urlaubsverwaltung.application.application.ApplicationRejectedEvent;
import org.synyx.urlaubsverwaltung.application.application.ApplicationRevokedEvent;
import org.synyx.urlaubsverwaltung.application.application.ApplicationUpdatedEvent;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeUpdatedEvent;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonCreatedEvent;
import org.synyx.urlaubsverwaltung.person.PersonPermissionsChangedEvent;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.Role;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNote;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteAcceptedEvent;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCancelledEvent;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCreatedEvent;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteDeletedEvent;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteToApplicationConvertedEvent;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteUpdatedEvent;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeConfiguredEvent;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.time.Month.NOVEMBER;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.TestDataCreator.createSickNote;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;

@ExtendWith(MockitoExtension.class)
class CompanyClosureApplicationEventListenerTest {

    private static final LocalDate TODAY = LocalDate.of(2026, DECEMBER, 3);
    private static final LocalDate JAN_1 = LocalDate.of(2026, JANUARY, 1);

    @Mock
    private CompanyClosureApplicationService service;
    @Mock
    private CompanyClosureService companyClosureService;
    @Mock
    private PersonService personService;

    private CompanyClosureApplicationEventListener sut;
    private Person person;

    @BeforeEach
    void setUp() {
        final Clock clock = Clock.fixed(TODAY.atStartOfDay(ZoneId.of("UTC")).toInstant(), ZoneId.of("UTC"));
        sut = new CompanyClosureApplicationEventListener(service, companyClosureService, personService, clock);
        person = new Person("muster", "Muster", "Marlene", "marlene@example.org");
        person.setId(1L);
    }

    @Test
    void personCreatedSyncsFromToday() {
        typedEntry();
        when(personService.getPersonByUsername("muster")).thenReturn(Optional.of(person));

        sut.on(new PersonCreatedEvent(this, 1L, "Marlene Muster", "muster", null, true, Instant.now()));

        verify(service).syncPerson(person, TODAY, TODAY);
    }

    @Test
    void permissionsGrantingUserSyncsFromToday() {
        typedEntry();
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));

        sut.on(PersonPermissionsChangedEvent.of(person, List.of(), List.of(Role.USER)));

        verify(service).syncPerson(person, TODAY, TODAY);
    }

    @Test
    void permissionsNotGrantingUserTriggerNothing() {
        sut.on(PersonPermissionsChangedEvent.of(person, List.of(Role.USER), List.of(Role.USER, Role.OFFICE)));

        verifyNoInteractions(service);
    }

    @Test
    void workingTimeConfiguredSyncsFromToday() {
        typedEntry();
        when(personService.getPersonByUsername("muster")).thenReturn(Optional.of(person));

        sut.on(WorkingTimeConfiguredEvent.of("muster", TODAY, List.of(1, 2), "GERMANY_BADEN_WUERTTEMBERG"));

        verify(service).syncPerson(person, TODAY, TODAY);
    }

    @Test
    void ownApplicationCancelledFillsGap() {
        typedEntry();
        sut.on(new ApplicationCancelledEvent(UUID.randomUUID(), Instant.now(), application(null)));

        verify(service).syncPerson(person, JAN_1, TODAY);
    }

    @Test
    void ownApplicationRejectedFillsGap() {
        typedEntry();
        sut.on(new ApplicationRejectedEvent(UUID.randomUUID(), Instant.now(), application(null)));

        verify(service).syncPerson(person, JAN_1, TODAY);
    }

    @Test
    void ownApplicationRevokedFillsGap() {
        typedEntry();
        sut.on(new ApplicationRevokedEvent(UUID.randomUUID(), Instant.now(), application(null)));

        verify(service).syncPerson(person, JAN_1, TODAY);
    }

    @Test
    void ownApplicationUpdatedFillsGap() {
        typedEntry();
        sut.on(new ApplicationUpdatedEvent(UUID.randomUUID(), Instant.now(), application(null), person));

        verify(service).syncPerson(person, JAN_1, TODAY);
    }

    @Test
    void linkedApplicationCancelledTriggersNothing() {
        sut.on(new ApplicationCancelledEvent(UUID.randomUUID(), Instant.now(), application(5L)));

        verifyNoInteractions(service);
    }

    @Test
    void sickNoteCreatedShrinksClosureApplication() {
        typedEntry();
        sut.on(new SickNoteCreatedEvent(UUID.randomUUID(), Instant.now(), sickNote(LocalDate.of(2026, NOVEMBER, 30))));

        verify(service).syncPerson(person, JAN_1, LocalDate.of(2026, NOVEMBER, 30));
    }

    @Test
    void sickNoteInTheFutureCancelsFromToday() {
        typedEntry();
        sut.on(new SickNoteUpdatedEvent(UUID.randomUUID(), Instant.now(), sickNote(LocalDate.of(2026, DECEMBER, 20))));

        verify(service).syncPerson(person, JAN_1, TODAY);
    }

    @Test
    void otherSickNoteEventsSync() {
        typedEntry();
        final SickNote sickNote = sickNote(LocalDate.of(2026, NOVEMBER, 30));
        sut.on(new SickNoteAcceptedEvent(UUID.randomUUID(), Instant.now(), sickNote));
        sut.on(new SickNoteCancelledEvent(UUID.randomUUID(), Instant.now(), sickNote));
        sut.on(new SickNoteDeletedEvent(UUID.randomUUID(), Instant.now(), sickNote));
        sut.on(new SickNoteToApplicationConvertedEvent(UUID.randomUUID(), Instant.now(), sickNote, application(null)));

        verify(service, times(4)).syncPerson(person, JAN_1, LocalDate.of(2026, NOVEMBER, 30));
    }

    @Test
    void vacationTypeUpdatedSyncsAll() {
        typedEntry();
        sut.on(VacationTypeUpdatedEvent.of(mock(VacationType.class)));

        verify(service).syncAll();
    }

    @Test
    void noTypedEntryTriggersNothing() {
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry(null)));

        sut.on(new ApplicationCancelledEvent(UUID.randomUUID(), Instant.now(), application(null)));
        sut.on(VacationTypeUpdatedEvent.of(mock(VacationType.class)));

        verifyNoInteractions(service);
    }

    private void typedEntry() {
        when(companyClosureService.getCompanyClosureEntries()).thenReturn(List.of(entry(7L)));
    }

    private static CompanyClosureEntry entry(Long vacationTypeId) {
        final CompanyClosureVersion version = new CompanyClosureVersion(
            new CompanyClosurePeriod(MonthDay.of(DECEMBER, 24), MonthDay.of(DECEMBER, 26)), FULL, null, vacationTypeId);
        return new CompanyClosureEntry(1L, locale -> "Weihnachten", Map.of(), List.of(version));
    }

    private Application application(Long companyClosureId) {
        final Application application = new Application();
        application.setPerson(person);
        application.setCompanyClosureId(companyClosureId);
        return application;
    }

    private SickNote sickNote(LocalDate start) {
        return createSickNote(person, start, start.plusDays(2), FULL);
    }
}
