package org.synyx.urlaubsverwaltung.application.statistics;

import de.focus_shift.launchpad.api.HasLaunchpad;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.springframework.boot.data.autoconfigure.web.DataWebProperties;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.SortDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.csv.CSVFile;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonPageRequest;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.PersonSortProperty;
import org.synyx.urlaubsverwaltung.reporting.ReportingPersonService;
import org.synyx.urlaubsverwaltung.search.HasPersonSearch;
import org.synyx.urlaubsverwaltung.search.PersonSearchUiFragmentSupplier;
import org.synyx.urlaubsverwaltung.search.PersonSuggestionUrlStrategy;
import org.synyx.urlaubsverwaltung.web.DateFormatAware;
import org.synyx.urlaubsverwaltung.web.FilterPeriod;
import org.synyx.urlaubsverwaltung.web.html.HtmlOptgroupDto;
import org.synyx.urlaubsverwaltung.web.html.HtmlOptionDto;
import org.synyx.urlaubsverwaltung.web.html.HtmlSelectDto;
import org.synyx.urlaubsverwaltung.web.html.PaginationDto;
import org.synyx.urlaubsverwaltung.web.html.PaginationPageLinkBuilder.QueryParam;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.IntStream;

import static org.synyx.urlaubsverwaltung.person.Role.APPLICATION_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.BOSS;
import static org.synyx.urlaubsverwaltung.person.Role.DEPARTMENT_HEAD;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.SECOND_STAGE_AUTHORITY;
import static java.lang.Integer.MAX_VALUE;
import static java.lang.invoke.MethodHandles.lookup;
import static java.net.URLEncoder.encode;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.time.temporal.TemporalAdjusters.lastDayOfYear;
import static java.util.stream.Collectors.joining;
import static org.slf4j.LoggerFactory.getLogger;
import static org.springframework.http.HttpStatus.OK;
import static org.springframework.util.StringUtils.hasText;
import static org.synyx.urlaubsverwaltung.application.statistics.ApplicationForLeaveStatisticsMapper.mapToApplicationForLeaveStatisticsDto;
import static org.synyx.urlaubsverwaltung.person.PersonPageRequest.PERSON_PREFIX;
import static org.synyx.urlaubsverwaltung.web.html.PaginationPageLinkBuilder.buildPageLinkPrefix;

/**
 * Controller to generate applications for leave statistics.
 */
@Controller
@RequestMapping({"/web/application/statistics", "/web/persons/me/applications/statistics"})
class ApplicationForLeaveStatisticsViewController implements HasLaunchpad, HasPersonSearch {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private static final String SEARCH_PARAM = "query";

    private final PersonService personService;
    private final ReportingPersonService reportingPersonService;
    private final ApplicationForLeaveStatisticsServiceImpl applicationForLeaveStatisticsService;
    private final ApplicationForLeaveStatisticsCsvExportService applicationForLeaveStatisticsCsvExportService;
    private final VacationTypeService vacationTypeService;
    private final DateFormatAware dateFormatAware;
    private final PersonSearchUiFragmentSupplier personSearchTemplateSupplier;
    private final DataWebProperties dataWebProperties;
    private final MessageSource messageSource;
    private final Clock clock;

    ApplicationForLeaveStatisticsViewController(
        PersonService personService, ReportingPersonService reportingPersonService,
        ApplicationForLeaveStatisticsServiceImpl applicationForLeaveStatisticsService,
        ApplicationForLeaveStatisticsCsvExportService applicationForLeaveStatisticsCsvExportService,
        VacationTypeService vacationTypeService, DateFormatAware dateFormatAware,
        PersonSearchUiFragmentSupplier personSearchTemplateSupplier,
        DataWebProperties dataWebProperties, MessageSource messageSource, Clock clock
    ) {
        this.personService = personService;
        this.reportingPersonService = reportingPersonService;
        this.applicationForLeaveStatisticsService = applicationForLeaveStatisticsService;
        this.applicationForLeaveStatisticsCsvExportService = applicationForLeaveStatisticsCsvExportService;
        this.vacationTypeService = vacationTypeService;
        this.dateFormatAware = dateFormatAware;
        this.personSearchTemplateSupplier = personSearchTemplateSupplier;
        this.dataWebProperties = dataWebProperties;
        this.messageSource = messageSource;
        this.clock = clock;
    }

    @Override
    public PersonSuggestionUrlStrategy personSuggestionUrlStrategy() {
        return (suggestion, context) ->
            "%s?%s=%s".formatted(context.getRequestPath(), SEARCH_PARAM, encode(suggestion.getNiceName(), UTF_8));
    }

    @Override
    public PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier() {
        return personSearchTemplateSupplier;
    }

    @GetMapping
    public String applicationForLeaveStatistics(
        @SortDefault(sort = PersonPageRequest.DEFAULT_PERSON_SORT_KEY, direction = Sort.Direction.ASC) Pageable pageable,
        @RequestParam(value = "from", defaultValue = "") String from,
        @RequestParam(value = "to", defaultValue = "") String to,
        @RequestParam(value = SEARCH_PARAM, required = false, defaultValue = "") String query,
        @RequestHeader(name = "Turbo-Frame", required = false) String turboFrame,
        Model model, Locale locale
    ) {
        final FilterPeriod period = toFilterPeriod(from, to, locale);
        final List<QueryParam> pageLinkParameters = List.of(
            new QueryParam("from", period.getStartDateIsoValue()),
            new QueryParam("to", period.getEndDateIsoValue())
        );
        final String pageLinkPrefix = buildPageLinkPrefix(pageable, pageLinkParameters);

        final HtmlSelectDto sortSelectDto = sortSelectDto(pageable.getSort());
        model.addAttribute("sortSelect", sortSelectDto);
        model.addAttribute("query", query);

        final List<String> errors = new ArrayList<>();
        if (period.startDate().getYear() != period.endDate().getYear()) {
            errors.add("applications.statistics.error.differentYear");
        }
        if (period.endDate().isBefore(period.startDate())) {
            errors.add("applications.statistics.error.endDateBeforeStartDate");
        }
        if (!errors.isEmpty()) {
            model.addAttribute("period", period);
            model.addAttribute("statisticsPagination", new PaginationDto<>(new PageImpl<>(List.of(), pageable, 0), pageLinkPrefix, dataWebProperties.getPageable()));
            model.addAttribute("errors", errors);
            return "application/application-statistics";
        }

        final Person signedInUser = personService.getSignedInUser();

        final Page<ApplicationForLeaveStatistics> personsPage =
            getStatisticsForPageable(pageable, query, signedInUser, period, false);

        final List<ApplicationForLeaveStatisticsDto> statisticsDtos = personsPage.stream()
            .map(applicationForLeaveStatistics -> mapToApplicationForLeaveStatisticsDto(applicationForLeaveStatistics, locale, messageSource)).toList();

        final List<Person> persons = personsPage.stream().map(ApplicationForLeaveStatistics::getPerson).toList();
        final Set<Long> personIdsWithOverview = reportingPersonService.getIdsOfPersonsWithOverview(signedInUser, persons);

        final boolean showPersonnelNumberColumn = statisticsDtos.stream()
            .anyMatch(statisticsDto -> hasText(statisticsDto.getPersonnelNumber()));

        final PageImpl<ApplicationForLeaveStatisticsDto> statisticsPage = new PageImpl<>(statisticsDtos, pageable, personsPage.getTotalElements());
        final PaginationDto<ApplicationForLeaveStatisticsDto> statisticsPagination = new PaginationDto<>(statisticsPage, pageLinkPrefix, dataWebProperties.getPageable());

        model.addAttribute("statisticsPagination", statisticsPagination);
        model.addAttribute("paginationPageNumbers", IntStream.range(0, personsPage.getTotalPages()).boxed().toList());
        model.addAttribute("sortQuery", pageable.getSort().stream().map(ApplicationForLeaveStatisticsViewController::sortQueryOf).collect(joining("&")));
        model.addAttribute("period", period);
        model.addAttribute("from", period.startDate());
        model.addAttribute("to", period.endDate());
        model.addAttribute("statistics", statisticsDtos);
        model.addAttribute("personIdsWithOverview", personIdsWithOverview);
        model.addAttribute("showPersonnelNumberColumn", showPersonnelNumberColumn);
        // same roles as the download of the absences, see ApplicationForLeaveExportViewController
        model.addAttribute("canExportAbsences", signedInUser.hasAnyRole(OFFICE, BOSS, DEPARTMENT_HEAD, SECOND_STAGE_AUTHORITY, APPLICATION_REPORT_VIEW));
        model.addAttribute("vacationTypes", vacationTypeDtos(locale));

        final boolean turboFrameRequested = "frame-statistics".equals(turboFrame);
        model.addAttribute("turboFrameRequested", turboFrameRequested);

        if (turboFrameRequested) {
            return "application/application-statistics::#frame-statistics";
        } else {
            return "application/application-statistics";
        }
    }

    private List<ApplicationForLeaveStatisticsVacationTypeDto> vacationTypeDtos(Locale locale) {
        return vacationTypeService.getAllVacationTypes().stream()
            .map(vacationType -> new ApplicationForLeaveStatisticsVacationTypeDto(vacationType.getLabel(locale), vacationType.getId()))
            .toList();
    }

    @GetMapping(value = "/download")
    public ResponseEntity<ByteArrayResource> downloadCSV(
        @SortDefault(sort = PersonPageRequest.DEFAULT_PERSON_SORT_KEY, direction = Sort.Direction.ASC) Pageable pageable,
        @RequestParam(value = "from", defaultValue = "") String from,
        @RequestParam(value = "to", defaultValue = "") String to,
        @RequestParam(value = "allElements", defaultValue = "false") boolean allElements,
        @RequestParam(value = SEARCH_PARAM, required = false, defaultValue = "") String query,
        Locale locale, HttpServletResponse response
    ) {
        final FilterPeriod period = toFilterPeriod(from, to, locale);

        // NOTE: Different years are not supported at the moment
        if (period.startDate().getYear() != period.endDate().getYear() || period.endDate().isBefore(period.startDate())) {
            return ResponseEntity.badRequest().build();
        }

        final Person signedInUser = personService.getSignedInUser();

        final Page<ApplicationForLeaveStatistics> statisticsPage = getStatisticsForPageable(pageable, query, signedInUser, period, allElements);
        final List<ApplicationForLeaveStatistics> statistics = statisticsPage.getContent();

        final CSVFile csvFile = applicationForLeaveStatisticsCsvExportService.generateCSV(period, locale, statistics);
        LOG.info("CSV export \"application-statistics\" by person {} for {}..{}, {} rows", signedInUser.getId(), period.startDate(), period.endDate(), statistics.size());

        final HttpHeaders headers = new HttpHeaders();
        headers.setContentType(new MediaType("text", "csv", UTF_8));
        headers.setContentDisposition(ContentDisposition.builder("attachment").filename(csvFile.fileName(), UTF_8).build());

        return ResponseEntity.status(OK).headers(headers).body(csvFile.resource());
    }

    private Page<ApplicationForLeaveStatistics> getStatisticsForPageable(Pageable pageable, String query, Person signedInUser, FilterPeriod period, boolean allElements) {

        final String adaptedQuery = allElements ? "" : query;
        final PersonPageRequest personPageRequest = PersonPageRequest.ofApiPageable(pageable);

        // sorting by persons AND statistics is not supported by the UI. either person OR statistics.
        if (personPageRequest.getSort().isSorted()) {
            final PersonPageRequest request = allElements ? PersonPageRequest.of(0, MAX_VALUE, personPageRequest.getSort()) : personPageRequest;
            return applicationForLeaveStatisticsService.getStatisticsSortedByPerson(signedInUser, period, request, adaptedQuery);
        }

        final ApplicationForLeaveStatisticsPageRequest request = allElements
            ? ApplicationForLeaveStatisticsPageRequest.of(0, MAX_VALUE, pageable.getSort())
            : ApplicationForLeaveStatisticsPageRequest.of(pageable);

        return applicationForLeaveStatisticsService.getStatisticsSortedByStatistics(signedInUser, period, request, adaptedQuery);
    }

    private FilterPeriod toFilterPeriod(String startDateString, String endDateString, Locale locale) {
        final LocalDate firstDayOfYear = Year.now(clock).atDay(1);
        final LocalDate startDate = dateFormatAware.parse(startDateString, locale).orElse(firstDayOfYear);
        final LocalDate endDate = dateFormatAware.parse(endDateString, locale).orElseGet(() -> firstDayOfYear.with(lastDayOfYear()));
        return new FilterPeriod(startDate, endDate);
    }

    private static String sortQueryOf(Sort.Order order) {
        return order.getProperty() + "," + order.getDirection();
    }

    private static HtmlSelectDto sortSelectDto(Sort originalPersonSort) {

        final List<String> sortablePersonProperties = List.of(
            PersonSortProperty.FIRST_NAME.key(),
            PersonSortProperty.LAST_NAME.key()
        );

        final List<String> sortableStatisticsProperties = List.of(
            ApplicationForLeaveStatisticsSortProperty.TOTAL_ALLOWED_VACATION_DAYS_KEY,
            ApplicationForLeaveStatisticsSortProperty.TOTAL_WAITING_VACATION_DAYS_KEY,
            ApplicationForLeaveStatisticsSortProperty.LEFT_VACATION_DAYS_FOR_PERIOD_KEY,
            ApplicationForLeaveStatisticsSortProperty.LEFT_VACATION_DAYS_FOR_YEAR_KEY
        );

        final List<HtmlOptionDto> personOptions = sortOptionGroupDto(PERSON_PREFIX, sortablePersonProperties, originalPersonSort);
        final HtmlOptgroupDto personOptgroup = new HtmlOptgroupDto("applications.sort.optgroup.person.label", personOptions);

        final List<HtmlOptionDto> statisticsOptions = sortOptionGroupDto(ApplicationForLeaveStatisticsPageRequest.STATISTICS_PREFIX, sortableStatisticsProperties, originalPersonSort);
        final HtmlOptgroupDto statisticsOptgroup = new HtmlOptgroupDto("applications.sort.optgroup.statistics.label", statisticsOptions);

        return new HtmlSelectDto(List.of(personOptgroup, statisticsOptgroup));
    }

    private static List<HtmlOptionDto> sortOptionGroupDto(String propertyPrefix, List<String> properties, Sort sort) {
        final List<HtmlOptionDto> options = new ArrayList<>();

        for (String property : properties) {
            final Sort.Order order = sort.getOrderFor(hasText(propertyPrefix) ? propertyPrefix + "." + property : property);
            options.addAll(sortOptionDto(propertyPrefix, property, order));
        }

        return options;
    }

    private static List<HtmlOptionDto> sortOptionDto(String propertyPrefix, String property, Sort.Order order) {
        final String prefix = hasText(propertyPrefix) ? propertyPrefix + "." : "";
        return List.of(
            new HtmlOptionDto("applications.statistics.sort.%s.asc".formatted(property), prefix + property + ",asc", order != null && order.isAscending()),
            new HtmlOptionDto("applications.statistics.sort.%s.desc".formatted(property), prefix + property + ",desc", order != null && order.isDescending())
        );
    }
}
