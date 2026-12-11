package org.synyx.urlaubsverwaltung.sicknote.sickdays;

import de.focus_shift.launchpad.api.HasLaunchpad;
import org.springframework.boot.data.autoconfigure.web.DataWebProperties;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.SortDefault;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonPageRequest;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.reporting.ReportingPersonService;
import org.synyx.urlaubsverwaltung.search.HasPersonSearch;
import org.synyx.urlaubsverwaltung.search.PageableSearchQuery;
import org.synyx.urlaubsverwaltung.search.PersonSearchUiFragmentSupplier;
import org.synyx.urlaubsverwaltung.search.PersonSuggestionUrlStrategy;
import org.synyx.urlaubsverwaltung.web.DateFormatAware;
import org.synyx.urlaubsverwaltung.web.FilterPeriod;
import org.synyx.urlaubsverwaltung.web.html.HtmlOptgroupDto;
import org.synyx.urlaubsverwaltung.web.html.HtmlOptionDto;
import org.synyx.urlaubsverwaltung.web.html.HtmlSelectDto;
import org.synyx.urlaubsverwaltung.web.html.PaginationDto;
import org.synyx.urlaubsverwaltung.web.html.PaginationPageLinkBuilder.QueryParam;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

import static java.net.URLEncoder.encode;
import static java.math.RoundingMode.HALF_UP;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.time.temporal.TemporalAdjusters.lastDayOfYear;
import static java.util.stream.Collectors.joining;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.springframework.util.StringUtils.hasText;
import static org.synyx.urlaubsverwaltung.period.DateLimits.exceedsMaximumRequestedDuration;
import static org.synyx.urlaubsverwaltung.sicknote.sickdays.SickDays.SickDayType.TOTAL;
import static org.synyx.urlaubsverwaltung.sicknote.sickdays.SickDaysStatisticsService.CHILD_SICK_DAYS_SORT_KEY;
import static org.synyx.urlaubsverwaltung.sicknote.sickdays.SickDaysStatisticsService.SICK_DAYS_SORT_KEY;
import static org.synyx.urlaubsverwaltung.sicknote.sickdays.SickDays.SickDayType.WITH_AUB;
import static org.synyx.urlaubsverwaltung.web.html.PaginationPageLinkBuilder.buildPageLinkPrefix;

/**
 * Controller for overview about the sick days of all users.
 */
@Controller
@RequestMapping("/web")
public class SickDaysOverviewViewController implements HasLaunchpad, HasPersonSearch {

    private static final String SEARCH_PARAM = "query";

    private final SickDaysStatisticsService sickDaysStatisticsService;
    private final PersonService personService;
    private final ReportingPersonService reportingPersonService;
    private final DateFormatAware dateFormatAware;
    private final PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier;
    private final DataWebProperties dataWebProperties;
    private final Clock clock;

    SickDaysOverviewViewController(
        SickDaysStatisticsService sickDaysStatisticsService,
        PersonService personService,
        ReportingPersonService reportingPersonService,
        DateFormatAware dateFormatAware,
        PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier,
        DataWebProperties dataWebProperties,
        Clock clock
    ) {
        this.sickDaysStatisticsService = sickDaysStatisticsService;
        this.personService = personService;
        this.reportingPersonService = reportingPersonService;
        this.dateFormatAware = dateFormatAware;
        this.personSearchUiFragmentSupplier = personSearchUiFragmentSupplier;
        this.dataWebProperties = dataWebProperties;
        this.clock = clock;
    }

    @Override
    public PersonSuggestionUrlStrategy personSuggestionUrlStrategy() {
        return (suggestion, request) ->
            "/web/sickdays?%s=%s".formatted(SEARCH_PARAM, encode(suggestion.getNiceName(), UTF_8));
    }

    @Override
    public PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier() {
        return personSearchUiFragmentSupplier;
    }

    @PreAuthorize("hasAnyAuthority('OFFICE', 'SICK_NOTE_VIEW', 'DEPARTMENT_HEAD', 'SECOND_STAGE_AUTHORITY', 'SICK_NOTE_REPORT_VIEW')")
    @GetMapping("/sickdays")
    public String periodsSickNotes(
        @RequestParam(value = "from", defaultValue = "") String from,
        @RequestParam(value = "to", defaultValue = "") String to,
        @RequestParam(value = SEARCH_PARAM, required = false, defaultValue = "") String query,
        @RequestParam(value = "bem", defaultValue = "false") boolean bem,
        @SortDefault(sort = PersonPageRequest.DEFAULT_PERSON_SORT_KEY, direction = Sort.Direction.ASC) Pageable pageable,
        @RequestHeader(name = "Turbo-Frame", required = false) String turboFrame,
        Model model, Locale locale
    ) {
        final LocalDate today = LocalDate.now(clock);
        final FilterPeriod defaultPeriod = bem ? lastTwelveMonths(today) : calendarYear(today);
        final LocalDate startDate = dateFormatAware.parse(from, locale).orElse(defaultPeriod.startDate());
        final LocalDate endDate = dateFormatAware.parse(to, locale).orElse(defaultPeriod.endDate());
        final FilterPeriod period = new FilterPeriod(startDate, endDate);

        final Person signedInUser = personService.getSignedInUser();

        final boolean bemFilterAllowed = signedInUser.hasRole(OFFICE);
        if (bem && !bemFilterAllowed) {
            throw new AccessDeniedException("Person id=%s is not allowed to filter persons eligible for a BEM".formatted(signedInUser.getId()));
        }

        final Page<SickDaysDetailedStatistics> sickDaysStatisticsPage;
        final List<SickDaysOverviewDto> sickDaysOverviewDtos;

        if (period.endDate().isBefore(period.startDate())) {
            sickDaysStatisticsPage = Page.empty(pageable);
            sickDaysOverviewDtos = List.of();
            model.addAttribute("errorPeriod", "sicknotes.daysOverview.sickDays.error.endDateBeforeStartDate");
        } else if (exceedsMaximumRequestedDuration(period.startDate(), period.endDate())) {
            sickDaysStatisticsPage = Page.empty(pageable);
            sickDaysOverviewDtos = List.of();
            model.addAttribute("errorPeriod", "sicknotes.daysOverview.sickDays.error.periodTooLong");
        } else {

            final PageableSearchQuery searchQuery = new PageableSearchQuery(pageable, query);
            if (bem) {
                sickDaysStatisticsPage = sickDaysStatisticsService.getAllBemEligible(signedInUser, period.startDate(), period.endDate(), searchQuery);
            } else {
                sickDaysStatisticsPage = sickDaysStatisticsService.getAll(signedInUser, period.startDate(), period.endDate(), searchQuery);
            }

            sickDaysOverviewDtos = sickDaysStatisticsPage.stream()
                .map(statistic -> toSickDaysOverviewDto(statistic, period.startDate(), period.endDate()))
                .toList();
        }

        final PageImpl<SickDaysOverviewDto> statisticsPage = new PageImpl<>(sickDaysOverviewDtos, pageable, sickDaysStatisticsPage.getTotalElements());
        final List<QueryParam> pageLinkParameters = new ArrayList<>();
        pageLinkParameters.add(new QueryParam("from", from));
        pageLinkParameters.add(new QueryParam("to", to));
        pageLinkParameters.add(new QueryParam(SEARCH_PARAM, query));
        if (bem) {
            pageLinkParameters.add(new QueryParam("bem", "true"));
        }
        final String pageLinkPrefix = buildPageLinkPrefix(sickDaysStatisticsPage.getPageable(), pageLinkParameters);

        model.addAttribute("statisticsPagination", new PaginationDto<>(statisticsPage, pageLinkPrefix, dataWebProperties.getPageable()));
        model.addAttribute("paginationPageNumbers", IntStream.range(0, sickDaysStatisticsPage.getTotalPages()).boxed().toList());
        model.addAttribute("sortQuery", pageable.getSort().stream().map(SickDaysOverviewViewController::sortQueryOf).collect(joining("&")));

        final HtmlSelectDto sortSelectDto = sortSelectDto(pageable.getSort());
        model.addAttribute("sortSelect", sortSelectDto);

        model.addAttribute("query", query);

        model.addAttribute("today", today);
        model.addAttribute("from", period.startDate());
        model.addAttribute("to", period.endDate());
        model.addAttribute("period", period);

        model.addAttribute("bem", bem);
        model.addAttribute("bemFilterAllowed", bemFilterAllowed);
        model.addAttribute("bemPeriodHint", bemPeriodHint(period, today));

        model.addAttribute("showPersonnelNumberColumn", personnelNumberAvailable(sickDaysStatisticsPage.getContent()));

        final List<Person> persons = sickDaysStatisticsPage.stream().map(SickDaysDetailedStatistics::getPerson).toList();
        model.addAttribute("personIdsWithOverview", reportingPersonService.getIdsOfPersonsWithOverview(signedInUser, persons));

        final boolean turboFrameRequested = "frame-statistics".equals(turboFrame);
        if (turboFrameRequested) {
            model.addAttribute("turboFrameRequested", true);
            return "sicknote/sick_days::#frame-statistics";
        } else {
            return "sicknote/sick_days";
        }
    }

    private static FilterPeriod calendarYear(LocalDate today) {
        final LocalDate firstDayOfYear = Year.from(today).atDay(1);
        return new FilterPeriod(firstDayOfYear, firstDayOfYear.with(lastDayOfYear()));
    }

    private static FilterPeriod lastTwelveMonths(LocalDate today) {
        // BEM considers twelve months, today included
        return new FilterPeriod(today.minusYears(1).plusDays(1), today);
    }

    private static String bemPeriodHint(FilterPeriod period, LocalDate today) {
        if (!period.endDate().isBefore(period.startDate().plusYears(1))) {
            return "sicknotes.daysOverview.bem.periodLongerThanAYear";
        }
        if (!period.equals(lastTwelveMonths(today))) {
            return "sicknotes.daysOverview.bem.periodNotTheLastTwelveMonths";
        }
        return null;
    }

    private static String sortQueryOf(Sort.Order order) {
        return order.getProperty() + "," + order.getDirection();
    }

    private static HtmlSelectDto sortSelectDto(Sort originalPersonSort) {

        final List<HtmlOptionDto> personOptions = sortOptionGroupDto("person", List.of("firstName", "lastName"), originalPersonSort);
        final HtmlOptgroupDto personOptgroup = new HtmlOptgroupDto("sicknotes.sort.optgroup.person.label", personOptions);

        final List<String> statisticsProperties = List.of(SICK_DAYS_SORT_KEY, CHILD_SICK_DAYS_SORT_KEY);
        final List<HtmlOptionDto> statisticsOptions = sortOptionGroupDto("", statisticsProperties, originalPersonSort);
        final HtmlOptgroupDto statisticsOptgroup = new HtmlOptgroupDto("sicknotes.sort.optgroup.statistics.label", statisticsOptions);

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
            new HtmlOptionDto("sicknotes.statistics.sort.%s.asc".formatted(property), prefix + property + ",asc", order != null && order.isAscending()),
            new HtmlOptionDto("sicknotes.statistics.sort.%s.desc".formatted(property), prefix + property + ",desc", order != null && order.isDescending())
        );
    }

    private static SickDaysOverviewDto toSickDaysOverviewDto(SickDaysDetailedStatistics statistics, LocalDate from, LocalDate to) {

        final Person person = statistics.getPerson();
        final SickDays sickDays = statistics.getSickDays(from, to);
        final SickDays childSickDays = statistics.getChildSickDays(from, to);

        return SickDaysOverviewDto.builder()
            .personId(person.getId())
            .personnelNumber(statistics.getPersonalNumber())
            .personFirstName(person.getFirstName())
            .personLastName(person.getLastName())
            .personNiceName(person.getNiceName())
            .personInitials(person.getInitials())
            .personAvatarUrl(person.getGravatarURL())
            .amountSickDays(sickDays.getDays().get(TOTAL.name()))
            .amountSickDaysWithAUB(sickDays.getDays().get(WITH_AUB.name()))
            .amountChildSickDays(childSickDays.getDays().get(TOTAL.name()))
            .amountChildSickNoteDaysWithAUB(childSickDays.getDays().get(WITH_AUB.name()))
            .bemEligibility(statistics.getBemEligibility().map(SickDaysOverviewViewController::toBemEligibilityDto).orElse(null))
            .build();
    }

    private static SickDaysOverviewDto.BemEligibilityDto toBemEligibilityDto(BemEligibility bemEligibility) {
        final Long continuousCalendarDays = bemEligibility.continuousSince() == null ? null : bemEligibility.continuousCalendarDays();
        final BigDecimal repeatedWeeks = bemEligibility.repeatedSince() == null ? null : bemEligibility.repeatedWeeks().setScale(1, HALF_UP);
        return new SickDaysOverviewDto.BemEligibilityDto(bemEligibility.since(), continuousCalendarDays, repeatedWeeks);
    }

    private boolean personnelNumberAvailable(List<SickDaysDetailedStatistics> sickDaysStatistics) {
        return sickDaysStatistics.stream().anyMatch(statistics -> hasText(statistics.getPersonalNumber()));
    }
}
