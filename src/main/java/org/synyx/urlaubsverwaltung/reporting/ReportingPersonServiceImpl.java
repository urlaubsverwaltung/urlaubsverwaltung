package org.synyx.urlaubsverwaltung.reporting;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.department.DepartmentService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonActivePeriod;
import org.synyx.urlaubsverwaltung.person.PersonActivePeriodService;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonPageable;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.search.SortComparator;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNotePermissionEvaluator;

import java.time.Clock;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static java.util.stream.Collectors.toSet;
import static org.synyx.urlaubsverwaltung.person.Role.APPLICATION_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.BOSS;
import static org.synyx.urlaubsverwaltung.person.Role.DEPARTMENT_HEAD;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.SECOND_STAGE_AUTHORITY;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_REPORT_VIEW;

@Service
class ReportingPersonServiceImpl implements ReportingPersonService {

    private final PersonService personService;
    private final DepartmentService departmentService;
    private final PersonActivePeriodService personActivePeriodService;
    private final SickNotePermissionEvaluator sickNotePermissionEvaluator;
    private final Clock clock;

    ReportingPersonServiceImpl(
        PersonService personService,
        DepartmentService departmentService,
        PersonActivePeriodService personActivePeriodService,
        SickNotePermissionEvaluator sickNotePermissionEvaluator,
        Clock clock
    ) {
        this.personService = personService;
        this.departmentService = departmentService;
        this.personActivePeriodService = personActivePeriodService;
        this.sickNotePermissionEvaluator = sickNotePermissionEvaluator;
        this.clock = clock;
    }

    @Override
    public List<Person> getAbsenceReportingPersons(Person signedInUser, DateRange period) {
        final List<Person> candidates = absenceReportingCandidates(signedInUser, period);
        return activeIn(candidates, period);
    }

    @Override
    public List<Person> getSickNoteReportingPersons(Person signedInUser, DateRange period) {
        final List<Person> candidates = sickNoteReportingCandidates(signedInUser, period);
        return activeIn(candidates, period);
    }

    @Override
    public Page<Person> getAbsenceReportingPersons(Person signedInUser, DateRange period, PersonPageable pageable, String query) {
        final List<Person> persons = getAbsenceReportingPersons(signedInUser, period);
        return toPage(persons, pageable, query);
    }

    @Override
    public Page<Person> getSickNoteReportingPersons(Person signedInUser, DateRange period, PersonPageable pageable, String query) {
        final List<Person> persons = getSickNoteReportingPersons(signedInUser, period);
        return toPage(persons, pageable, query);
    }

    @Override
    public Set<Long> getIdsOfPersonsWithOverview(Person signedInUser, Collection<Person> reportingPersons) {

        // only the reporting permissions list persons whose data the user may not access otherwise, see the candidates below
        if (signedInUser.hasAnyRole(OFFICE, BOSS) || !signedInUser.hasAnyRole(APPLICATION_REPORT_VIEW, SICK_NOTE_REPORT_VIEW)) {
            return reportingPersons.stream().map(Person::getId).collect(toSet());
        }

        return reportingPersons.stream()
            .filter(person -> departmentService.isSignedInUserAllowedToAccessPersonData(signedInUser, person))
            .map(Person::getId)
            .collect(toSet());
    }

    private static Page<Person> toPage(List<Person> persons, PersonPageable personPageable, String query) {

        // the sort of the pageable breaks ties on the requested name by the other name
        final Pageable pageable = personPageable.toPageable();
        final List<Person> matchingPersons = persons.stream()
            .filter(person -> nameContains(person, query))
            .sorted(new SortComparator<>(Person.class, pageable.getSort()))
            .toList();

        if (pageable.isUnpaged()) {
            return new PageImpl<>(matchingPersons, pageable, matchingPersons.size());
        }

        final List<Person> content = matchingPersons.stream()
            .skip(pageable.getOffset())
            .limit(pageable.getPageSize())
            .toList();

        return new PageImpl<>(content, pageable, matchingPersons.size());
    }

    private static boolean nameContains(Person person, String query) {
        return person.getNiceName().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
    }

    private List<Person> absenceReportingCandidates(Person signedInUser, DateRange period) {

        if (signedInUser.hasAnyRole(OFFICE, BOSS, APPLICATION_REPORT_VIEW)) {
            return personService.getAllPersons();
        }

        return managedMembersIfAny(signedInUser, period);
    }

    private List<Person> sickNoteReportingCandidates(Person signedInUser, DateRange period) {

        if (signedInUser.hasRole(SICK_NOTE_REPORT_VIEW) || sickNotePermissionEvaluator.isAllowedToViewSickNotesOfAllPersons(signedInUser)) {
            return personService.getAllPersons();
        }

        return managedMembersIfAny(signedInUser, period);
    }

    private List<Person> managedMembersIfAny(Person signedInUser, DateRange period) {

        if (signedInUser.hasAnyRole(DEPARTMENT_HEAD, SECOND_STAGE_AUTHORITY)) {
            return managedMembers(signedInUser, period);
        }

        return List.of();
    }

    private List<Person> managedMembers(Person signedInUser, DateRange period) {
        return yearsOf(period)
            .map(year -> departmentService.getMembersOfLedDepartments(signedInUser, year))
            .flatMap(List::stream)
            .distinct()
            .toList();
    }

    private static Stream<Year> yearsOf(DateRange period) {
        final Year firstYear = Year.from(period.startDate());
        final Year lastYear = Year.from(period.endDate());
        return Stream.iterate(firstYear, year -> !year.isAfter(lastYear), year -> year.plusYears(1));
    }

    private List<Person> activeIn(List<Person> candidates, DateRange period) {

        // an external person is left out of every period, also of those in which they were internal
        final List<Person> internalCandidates = candidates.stream().filter(person -> !person.isExternal()).toList();
        if (internalCandidates.isEmpty()) {
            return List.of();
        }

        final ZoneId zone = clock.getZone();
        final Instant from = period.startDate().atStartOfDay(zone).toInstant();
        final Instant to = period.endDate().plusDays(1).atStartOfDay(zone).toInstant();

        final List<PersonId> personIds = internalCandidates.stream().map(Person::getIdAsPersonId).toList();
        final Map<PersonId, List<PersonActivePeriod>> activePeriodsByPersonId =
            personActivePeriodService.getActivePeriodsOverlapping(personIds, from, to);

        return internalCandidates.stream()
            .filter(person -> hasActivePeriod(person, activePeriodsByPersonId))
            .toList();
    }

    private static boolean hasActivePeriod(Person person, Map<PersonId, List<PersonActivePeriod>> activePeriodsByPersonId) {
        final List<PersonActivePeriod> activePeriods = activePeriodsByPersonId.getOrDefault(person.getIdAsPersonId(), List.of());
        return !activePeriods.isEmpty();
    }
}
