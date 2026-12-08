package org.synyx.urlaubsverwaltung.companyclosure.application;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationCancelledEvent;
import org.synyx.urlaubsverwaltung.application.application.ApplicationRejectedEvent;
import org.synyx.urlaubsverwaltung.application.application.ApplicationRevokedEvent;
import org.synyx.urlaubsverwaltung.application.application.ApplicationUpdatedEvent;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeUpdatedEvent;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonCreatedEvent;
import org.synyx.urlaubsverwaltung.person.PersonPermissionsChangedEvent;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNote;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteAcceptedEvent;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCancelledEvent;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCreatedEvent;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteSubmittedEvent;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteToApplicationConvertedEvent;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteUpdatedEvent;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeConfiguredEvent;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;

import static java.util.Collections.min;
import static java.util.List.of;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

/**
 * Keeps the applications of company closures with an absence type in step with changes of persons, their own
 * applications, their sick notes and their working time. Without a closure with an absence type the sync does nothing.
 *
 * <p>There is no trigger for a deleted sick note: it is only deleted together with its person, who must not get
 * applications anymore. The listeners of {@code PersonActivePeriodEventListener} run first, so the active period of the
 * person is in place when the sync reads it.
 */
@Component
class CompanyClosureApplicationEventListener {

    private final CompanyClosureApplicationService companyClosureApplicationService;
    private final CompanyClosureService companyClosureService;
    private final PersonService personService;
    private final Clock clock;

    CompanyClosureApplicationEventListener(CompanyClosureApplicationService companyClosureApplicationService,
                                           CompanyClosureService companyClosureService, PersonService personService,
                                           Clock clock) {
        this.companyClosureApplicationService = companyClosureApplicationService;
        this.companyClosureService = companyClosureService;
        this.personService = personService;
        this.clock = clock;
    }

    @EventListener
    void on(PersonCreatedEvent event) {
        personService.getPersonByUsername(event.getUsername()).ifPresent(this::syncFromToday);
    }

    @EventListener
    void on(PersonPermissionsChangedEvent event) {
        if (event.grantedPermissions().contains(USER)) {
            personService.getPersonByID(event.personId()).ifPresent(this::syncFromToday);
        }
    }

    @EventListener
    void on(WorkingTimeConfiguredEvent event) {
        personService.getPersonByUsername(event.username()).ifPresent(this::syncFromToday);
    }

    @EventListener
    void on(ApplicationCancelledEvent event) {
        syncOwnApplication(event.application());
    }

    @EventListener
    void on(ApplicationRejectedEvent event) {
        syncOwnApplication(event.application());
    }

    @EventListener
    void on(ApplicationRevokedEvent event) {
        syncOwnApplication(event.application());
    }

    @EventListener
    void on(ApplicationUpdatedEvent event) {
        syncOwnApplication(event.application());
    }

    @EventListener
    void on(SickNoteCreatedEvent event) {
        syncSickNote(event.sickNote());
    }

    /**
     * A submitted sick note already takes its days, like an accepted one.
     */
    @EventListener
    void on(SickNoteSubmittedEvent event) {
        syncSickNote(event.sickNote());
    }

    @EventListener
    void on(SickNoteUpdatedEvent event) {
        syncSickNote(event.sickNote());
    }

    @EventListener
    void on(SickNoteAcceptedEvent event) {
        syncSickNote(event.sickNote());
    }

    @EventListener
    void on(SickNoteCancelledEvent event) {
        syncSickNote(event.sickNote());
    }

    @EventListener
    void on(SickNoteToApplicationConvertedEvent event) {
        syncSickNote(event.sickNote());
    }

    /**
     * A category change in the absence type settings: a type that is no longer holiday cancels future applications.
     */
    @EventListener
    void on(VacationTypeUpdatedEvent event) {
        final Long updatedTypeId = event.updatedVacationType().getId();
        final boolean used = companyClosureService.getCompanyClosureEntries().stream()
            .flatMap(entry -> entry.versions().stream())
            .anyMatch(version -> updatedTypeId.equals(version.vacationTypeId()));
        if (used) {
            companyClosureApplicationService.syncAll();
        }
    }

    private void syncFromToday(Person person) {
        final LocalDate today = LocalDate.now(clock);
        sync(person, today, today);
    }

    private void syncOwnApplication(Application application) {
        if (application.getCompanyClosureId() == null) {
            sync(application.getPerson(), Year.now(clock).atDay(1), LocalDate.now(clock));
        }
    }

    private void syncSickNote(SickNote sickNote) {
        final LocalDate cancelFrom = min(of(LocalDate.now(clock), sickNote.getStartDate()));
        sync(sickNote.getPerson(), Year.now(clock).atDay(1), cancelFrom);
    }

    private void sync(Person person, LocalDate createFrom, LocalDate cancelFrom) {
        companyClosureApplicationService.syncPerson(person, createFrom, cancelFrom);
    }
}
