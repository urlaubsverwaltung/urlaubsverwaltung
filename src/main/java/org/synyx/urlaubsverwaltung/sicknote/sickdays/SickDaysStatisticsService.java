package org.synyx.urlaubsverwaltung.sicknote.sickdays;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.department.DepartmentService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonPageRequest;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.basedata.PersonBasedata;
import org.synyx.urlaubsverwaltung.person.basedata.PersonBasedataService;
import org.synyx.urlaubsverwaltung.reporting.ReportingPersonService;
import org.synyx.urlaubsverwaltung.search.PageableSearchQuery;
import org.synyx.urlaubsverwaltung.search.SortComparator;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNote;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNotePermissionEvaluator;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteService;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTime;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.Comparator.reverseOrder;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toMap;
import static org.synyx.urlaubsverwaltung.person.PersonPageRequest.PERSON_PREFIX;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.sicknote.sickdays.SickDays.SickDayType.TOTAL;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteStatus.ACTIVE;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteStatus.activeStatuses;

@Service
@Transactional
public class SickDaysStatisticsService {

    static final String SICK_DAYS_SORT_KEY = "sickDays";
    static final String CHILD_SICK_DAYS_SORT_KEY = "childSickDays";

    private static final Sort BY_PERSON_NAME = Sort.by(PERSON_PREFIX + ".firstName", PERSON_PREFIX + ".lastName");

    private final SickNoteService sickNoteService;
    private final DepartmentService departmentService;
    private final PersonBasedataService personBasedataService;
    private final PersonService personService;
    private final ReportingPersonService reportingPersonService;
    private final SickNotePermissionEvaluator sickNotePermissionEvaluator;
    private final WorkingTimeService workingTimeService;

    @Autowired
    SickDaysStatisticsService(SickNoteService sickNoteService, DepartmentService departmentService, PersonBasedataService personBasedataService,
                              PersonService personService, ReportingPersonService reportingPersonService,
                              SickNotePermissionEvaluator sickNotePermissionEvaluator, WorkingTimeService workingTimeService) {
        this.sickNoteService = sickNoteService;
        this.departmentService = departmentService;
        this.personBasedataService = personBasedataService;
        this.personService = personService;
        this.reportingPersonService = reportingPersonService;
        this.sickNotePermissionEvaluator = sickNotePermissionEvaluator;
        this.workingTimeService = workingTimeService;
    }

    /**
     * Returns a page of the sick notes detailed statistics of the persons the person is allowed to access.
     * <p>
     * The page is sorted by person, or by the sick days or child sick days within the period with the sort properties
     * {@link #SICK_DAYS_SORT_KEY} and {@link #CHILD_SICK_DAYS_SORT_KEY}.
     *
     * @param person to ask for the statistics
     * @param from   a specific date
     * @param to     a specific date
     * @return page of {@link SickDaysDetailedStatistics} that the person can access
     */
    Page<SickDaysDetailedStatistics> getAll(Person person, LocalDate from, LocalDate to, PageableSearchQuery pageableSearchQuery) {

        final Pageable pageable = pageableSearchQuery.getPageable();

        final DateRange period = new DateRange(from, to);
        final Page<Person> relevantMembersPage = getMembersForPerson(person, period, pageableSearchQuery);
        final List<Person> relevantMembers = relevantMembersPage.getContent();
        final List<Long> relevantPersonIds = relevantMembers.stream().map(Person::getId).toList();
        final List<SickNote> sickNotes = getSickNotes(person, relevantMembers, from, to);
        final Map<Person, List<SickNote>> sickNotesByPerson = sickNotes.stream().collect(groupingBy(SickNote::getPerson));

        final Map<PersonId, PersonBasedata> basedataByPersonId = personBasedataService.getBasedataByPersonId(relevantPersonIds);
        final Map<PersonId, List<String>> departmentsByPersonId = departmentService.getDepartmentNamesByMembers(relevantMembers);

        final List<SickDaysDetailedStatistics> statistics = relevantMembers.stream()
            .map(member -> toSickDaysDetailedStatistics(member, sickNotesByPerson, basedataByPersonId, departmentsByPersonId, Map.of()))
            .toList();

        if (relevantMembersPage.getPageable().isPaged()) {
            // the persons are sorted and paged already
            return new PageImpl<>(statistics, pageable, relevantMembersPage.getTotalElements());
        }

        // all persons have been fetched to sort them by their sick days, the page is cut out afterwards
        final List<SickDaysDetailedStatistics> content = sortedBySickDays(statistics, pageable.getSort(), from, to).stream()
            .skip(pageable.getOffset())
            .limit(pageable.getPageSize())
            .toList();

        return new PageImpl<>(content, pageable, relevantMembersPage.getTotalElements());
    }

    /**
     * Returns a page of the sick notes detailed statistics of the persons eligible for a BEM within the period, see
     * {@link BemEligibility}. Only a person with the role OFFICE gets them, any other person
     * an empty page.
     * <p>
     * The page is sorted like the one of {@link #getAll(Person, LocalDate, LocalDate, PageableSearchQuery)}. The sick
     * days of the statistics count the active sick notes only, like there, the eligibility counts submitted ones as well.
     *
     * @param person to ask for the statistics
     * @param from   a specific date
     * @param to     a specific date
     * @return page of {@link SickDaysDetailedStatistics} with their {@link BemEligibility}
     */
    Page<SickDaysDetailedStatistics> getAllBemEligible(Person person, LocalDate from, LocalDate to, PageableSearchQuery pageableSearchQuery) {

        final Pageable pageable = pageableSearchQuery.getPageable();

        if (!person.hasRole(OFFICE)) {
            return Page.empty(pageable);
        }

        final DateRange period = new DateRange(from, to);

        // eligibility is known after the calculation only, all persons are fetched and the page is cut out afterwards
        final List<Person> persons = personService.getActivePersons(PersonPageRequest.unpaged(), pageableSearchQuery.getQuery()).getContent();
        final Map<Person, List<SickNote>> sickNotesByPerson = sickNoteService.getForStatesAndPerson(activeStatuses(), persons, from, to).stream()
            .collect(groupingBy(SickNote::getPerson));

        final List<Person> personsWithSickNotes = persons.stream().filter(sickNotesByPerson::containsKey).toList();
        final Map<Person, Map<DateRange, WorkingTime>> workingTimesByPerson = workingTimeService.getWorkingTimesByPersonsAndDateRange(personsWithSickNotes, period);

        final Map<Person, BemEligibility> eligibilityByPerson = personsWithSickNotes.stream()
            .collect(toMap(identity(), sickPerson -> bemEligibility(sickPerson, sickNotesByPerson, workingTimesByPerson, period)));

        final List<Person> eligiblePersons = personsWithSickNotes.stream()
            .filter(sickPerson -> eligibilityByPerson.get(sickPerson).isEligible())
            .toList();
        final List<Long> eligiblePersonIds = eligiblePersons.stream().map(Person::getId).toList();
        final Map<PersonId, PersonBasedata> basedataByPersonId = personBasedataService.getBasedataByPersonId(eligiblePersonIds);
        final Map<PersonId, List<String>> departmentsByPersonId = departmentService.getDepartmentNamesByMembers(eligiblePersons);

        final Map<Person, List<SickNote>> activeSickNotesByPerson = sickNotesByPerson.values().stream()
            .flatMap(List::stream)
            .filter(sickNote -> sickNote.getStatus() == ACTIVE)
            .collect(groupingBy(SickNote::getPerson));

        final List<SickDaysDetailedStatistics> statistics = eligiblePersons.stream()
            .map(eligiblePerson -> toSickDaysDetailedStatistics(eligiblePerson, activeSickNotesByPerson, basedataByPersonId, departmentsByPersonId, eligibilityByPerson))
            .sorted(new SortComparator<>(SickDaysDetailedStatistics.class, pageable.getSort()))
            .toList();

        final List<SickDaysDetailedStatistics> content = sortedBySickDays(statistics, pageable.getSort(), from, to).stream()
            .skip(pageable.getOffset())
            .limit(pageable.getPageSize())
            .toList();

        return new PageImpl<>(content, pageable, statistics.size());
    }

    private static BemEligibility bemEligibility(Person person, Map<Person, List<SickNote>> sickNotesByPerson,
                                                 Map<Person, Map<DateRange, WorkingTime>> workingTimesByPerson, DateRange period) {
        final Map<DateRange, WorkingTime> workingTimes = workingTimesByPerson.getOrDefault(person, Map.of());
        return BemEligibility.of(sickNotesByPerson.get(person), workingTimes, period);
    }

    private static SickDaysDetailedStatistics toSickDaysDetailedStatistics(Person person, Map<Person, List<SickNote>> sickNotesByPerson,
                                                                           Map<PersonId, PersonBasedata> basedataByPersonId,
                                                                           Map<PersonId, List<String>> departmentsByPersonId,
                                                                           Map<Person, BemEligibility> eligibilityByPerson) {
        final PersonId personId = person.getIdAsPersonId();
        final String personnelNumber = basedataByPersonId.getOrDefault(personId, new PersonBasedata(personId, "", "")).personnelNumber();
        final List<String> departments = departmentsByPersonId.getOrDefault(personId, List.of());
        final List<SickNote> sickNotes = sickNotesByPerson.getOrDefault(person, List.of());
        return new SickDaysDetailedStatistics(personnelNumber, person, sickNotes, departments, eligibilityByPerson.get(person));
    }

    private static List<SickDaysDetailedStatistics> sortedBySickDays(List<SickDaysDetailedStatistics> statistics, Sort sort, LocalDate from, LocalDate to) {

        final Sort.Order sickDaysOrder = sort.getOrderFor(SICK_DAYS_SORT_KEY);
        if (sickDaysOrder != null) {
            return sortedBy(statistics, statistic -> statistic.getSickDays(from, to), sickDaysOrder);
        }

        final Sort.Order childSickDaysOrder = sort.getOrderFor(CHILD_SICK_DAYS_SORT_KEY);
        if (childSickDaysOrder != null) {
            return sortedBy(statistics, statistic -> statistic.getChildSickDays(from, to), childSickDaysOrder);
        }

        return statistics;
    }

    private static List<SickDaysDetailedStatistics> sortedBy(List<SickDaysDetailedStatistics> statistics,
                                                             Function<SickDaysDetailedStatistics, SickDays> sickDays,
                                                             Sort.Order order) {

        // the days are calculated once per person, a comparator would calculate them again for every comparison
        final Function<SickDaysDetailedStatistics, BigDecimal> totalDays = sickDays.andThen(SickDaysStatisticsService::totalOf);
        final Map<SickDaysDetailedStatistics, BigDecimal> totalDaysByStatistics = statistics.stream().collect(toMap(identity(), totalDays));

        final Comparator<BigDecimal> direction = order.isAscending() ? naturalOrder() : reverseOrder();
        final Comparator<SickDaysDetailedStatistics> byDays = comparing(totalDaysByStatistics::get, direction);
        final Comparator<SickDaysDetailedStatistics> byName = new SortComparator<>(SickDaysDetailedStatistics.class, BY_PERSON_NAME);

        return statistics.stream()
            .sorted(byDays.thenComparing(byName))
            .toList();
    }

    private static BigDecimal totalOf(SickDays sickDays) {
        return sickDays.getDays().get(TOTAL.name());
    }

    private List<SickNote> getSickNotes(Person person, List<Person> members, LocalDate from, LocalDate to) {
        if (person.hasRole(SICK_NOTE_REPORT_VIEW) || sickNotePermissionEvaluator.isAllowedToViewSickNotesOfOtherPersons(person)) {
            return sickNoteService.getForStatesAndPerson(List.of(ACTIVE), members, from, to);
        }

        return List.of();
    }

    private Page<Person> getMembersForPerson(Person person, DateRange period, PageableSearchQuery pageableSearchQuery) {
        final PersonPageRequest pageRequest = PersonPageRequest.ofApiPageable(pageableSearchQuery.getPageable());
        return reportingPersonService.getSickNoteReportingPersons(person, period, pageRequest, pageableSearchQuery.getQuery());
    }
}
