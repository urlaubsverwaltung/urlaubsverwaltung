package org.synyx.urlaubsverwaltung.application.export;

import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationForLeave;
import org.synyx.urlaubsverwaltung.application.application.ApplicationService;
import org.synyx.urlaubsverwaltung.department.DepartmentService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonPageRequest;
import org.synyx.urlaubsverwaltung.person.basedata.PersonBasedata;
import org.synyx.urlaubsverwaltung.person.basedata.PersonBasedataService;
import org.synyx.urlaubsverwaltung.reporting.ReportingPersonService;
import org.synyx.urlaubsverwaltung.search.PageableSearchQuery;
import org.synyx.urlaubsverwaltung.search.SortComparator;
import org.synyx.urlaubsverwaltung.workingtime.WorkDaysCountService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.function.Function;
import java.util.stream.Stream;

import static java.lang.invoke.MethodHandles.lookup;
import static java.util.stream.Collectors.groupingBy;
import static org.slf4j.LoggerFactory.getLogger;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.ALLOWED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.ALLOWED_CANCELLATION_REQUESTED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.TEMPORARY_ALLOWED;
import static org.synyx.urlaubsverwaltung.person.Role.APPLICATION_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.BOSS;
import static org.synyx.urlaubsverwaltung.person.Role.DEPARTMENT_HEAD;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.SECOND_STAGE_AUTHORITY;

@Service
@Transactional
class ApplicationForLeaveExportService {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private final ApplicationService applicationService;
    private final DepartmentService departmentService;
    private final PersonBasedataService personBasedataService;
    private final ReportingPersonService reportingPersonService;
    private final WorkDaysCountService workDaysCountService;

    @Autowired
    ApplicationForLeaveExportService(ApplicationService applicationService, DepartmentService departmentService,
                                     PersonBasedataService personBasedataService, ReportingPersonService reportingPersonService,
                                     WorkDaysCountService workDaysCountService) {
        this.applicationService = applicationService;
        this.departmentService = departmentService;
        this.personBasedataService = personBasedataService;
        this.reportingPersonService = reportingPersonService;
        this.workDaysCountService = workDaysCountService;
    }

    /**
     * Returns a list of all application for leaves that the person is allowed to access.
     *
     * @param person to ask for the export
     * @param from   a specific date
     * @param to     a specific date
     * @return list of all {@link ApplicationForLeaveExport} that the person can access
     */
    Page<ApplicationForLeaveExport> getAll(Person person, LocalDate from, LocalDate to, PageableSearchQuery pageableSearchQuery) {

        final Pageable pageable = pageableSearchQuery.getPageable();

        final DateRange period = new DateRange(from, to);
        final Page<Person> relevantMembersPage = getMembersForPerson(person, period, pageableSearchQuery);
        final List<Person> relevantMembers = relevantMembersPage.getContent();
        final List<Long> relevantPersonIds = relevantMembers.stream().map(Person::getId).toList();

        if (relevantPersonIds.isEmpty()) {
            return Page.empty();
        }

        final List<Application> applications = getApplications(person, relevantMembers, from, to);

        final Map<Person, List<Application>> applicationsByPerson = applications.stream().collect(groupingBy(Application::getPerson));
        for (Person member : relevantMembers) {
            applicationsByPerson.putIfAbsent(member, List.of());
        }


        final Map<PersonId, PersonBasedata> basedataByPersonId = personBasedataService.getBasedataByPersonId(relevantPersonIds);
        final Map<PersonId, List<String>> departmentsByPersonId = departmentService.getDepartmentNamesByMembers(relevantMembers);
        final Map<Application, SortedMap<Integer, BigDecimal>> workDaysByYearByApplication = workDaysCountService.getWorkDaysCountByYearForApplications(applications);

        Stream<ApplicationForLeaveExport> exportsStream = applicationsByPerson.entrySet()
            .stream()
            .map(toApplicationForLeaveExport(basedataByPersonId, departmentsByPersonId, workDaysByYearByApplication));

        if (relevantMembersPage.getPageable().isUnpaged()) {
            // we don't have to restrict the statistics if persons page is paged and or sorted already.
            // otherwise we have fetched ALL persons -> therefore skip and limit statistics content.
            exportsStream = exportsStream
                .skip((long) pageable.getPageNumber() * pageable.getPageSize())
                .limit(pageable.getPageSize());
        }

        final List<ApplicationForLeaveExport> content = exportsStream
            .sorted(new SortComparator<>(ApplicationForLeaveExport.class, pageable.getSort()))
            .toList();

        return new PageImpl<>(content, pageable, relevantMembersPage.getTotalElements());
    }

    private Function<Map.Entry<Person, List<Application>>, ApplicationForLeaveExport> toApplicationForLeaveExport(Map<PersonId, PersonBasedata> basedataForPersons, Map<PersonId, List<String>> departmentsForPersons, Map<Application, SortedMap<Integer, BigDecimal>> workDaysByYearByApplication) {
        return personListEntry ->
        {
            final Person person = personListEntry.getKey();
            final PersonId personId = person.getIdAsPersonId();
            final String personnelNumber = basedataForPersons.getOrDefault(personId, new PersonBasedata(personId, "", "")).personnelNumber();
            final List<String> departments = departmentsForPersons.getOrDefault(personId, List.of());
            final List<ApplicationForLeave> applicationForLeaves = personListEntry.getValue().stream()
                .map(app -> new ApplicationForLeave(app, workDaysByYearByApplication.get(app))).toList();
            return new ApplicationForLeaveExport(personnelNumber, person.getFirstName(), person.getLastName(), applicationForLeaves, departments);
        };
    }

    private List<Application> getApplications(Person person, List<Person> members, LocalDate from, LocalDate to) {
        if (person.hasAnyRole(OFFICE, BOSS, DEPARTMENT_HEAD, SECOND_STAGE_AUTHORITY, APPLICATION_REPORT_VIEW)) {
            return applicationService.getForStatesAndPerson(List.of(ALLOWED, TEMPORARY_ALLOWED, ALLOWED_CANCELLATION_REQUESTED), members, from, to);
        }

        return List.of();
    }

    private Page<Person> getMembersForPerson(Person person, DateRange period, PageableSearchQuery pageableSearchQuery) {

        PersonPageRequest pageRequest = PersonPageRequest.ofApiPageable(pageableSearchQuery.getPageable());

        // this has been / is a bug, we don't want to fix right now...
        // the pageNumber and pageSize must actually NOT be considered when the pageable doesn't contain info for person pagination
        if (pageRequest.isUnpaged()) {
            LOG.error("reached buggy path of fetching paginated persons for statistics, despite person should not be paginated.");
            final Pageable pageable = pageableSearchQuery.getPageable();
            pageRequest = PersonPageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        }

        return reportingPersonService.getAbsenceReportingPersons(person, period, pageRequest, pageableSearchQuery.getQuery());
    }
}
