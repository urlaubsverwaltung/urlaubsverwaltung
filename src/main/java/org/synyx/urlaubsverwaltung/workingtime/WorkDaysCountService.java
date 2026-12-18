package org.synyx.urlaubsverwaltung.workingtime;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosure;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.publicholiday.PublicHoliday;
import org.synyx.urlaubsverwaltung.publicholiday.PublicHolidaysService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

import static java.math.RoundingMode.UNNECESSARY;
import static java.time.format.DateTimeFormatter.ofPattern;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toMap;
import static org.synyx.urlaubsverwaltung.period.DateLimits.requireCalculableDuration;
import static org.synyx.urlaubsverwaltung.util.DateAndTimeFormat.DD_MM_YYYY;

@Service
public class WorkDaysCountService {

    private final PublicHolidaysService publicHolidaysService;
    private final WorkingTimeService workingTimeService;
    private final CompanyClosureService companyClosureService;

    @Autowired
    public WorkDaysCountService(
        PublicHolidaysService publicHolidaysService,
        WorkingTimeService workingTimeService,
        CompanyClosureService companyClosureService
    ) {
        this.publicHolidaysService = publicHolidaysService;
        this.workingTimeService = workingTimeService;
        this.companyClosureService = companyClosureService;
    }

    /**
     * This method calculates how many workdays are used in the stated period (from start date to end date) considering
     * the personal working time of the given person, getNumberOfPublicHolidays calculates the number of official
     * holidays within the personal workdays period. Number of workdays results from difference between personal
     * workdays and official holidays.
     *
     * @param dayLength personal daily working time of the given person
     * @param startDate start day of the period to calculate the working days
     * @param endDate   last day of the period to calculate the working days, must be after <code>startDate</code>
     * @param person    to calculate workdays in a certain time period
     * @return number of workdays in a certain time period
     * @throws IllegalArgumentException when <code>endDate</code> is before <code>startDate</code>
     */
    public BigDecimal getWorkDaysCount(DayLength dayLength, LocalDate startDate, LocalDate endDate, Person person) {

        final BigDecimal workDays = getWorkDaysByYear(dayLength, startDate, endDate, person).values().stream()
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        return applyDayLength(workDays, dayLength);
    }

    /**
     * Calculates the workdays like {@link #getWorkDaysCount(DayLength, LocalDate, LocalDate, Person)}, but split
     * into the years the given period spans. Every year of the period is present in the result,
     * even when it contains no workdays.
     *
     * @param dayLength personal daily working time of the given person
     * @param startDate start day of the period to calculate the working days
     * @param endDate   last day of the period to calculate the working days, must be after <code>startDate</code>
     * @param person    to calculate workdays in a certain time period
     * @return number of workdays for each year of the period, sorted by year
     * @throws IllegalArgumentException when <code>endDate</code> is before <code>startDate</code>
     */
    public SortedMap<Integer, BigDecimal> getWorkDaysCountByYear(DayLength dayLength, LocalDate startDate, LocalDate endDate, Person person) {

        final SortedMap<Integer, BigDecimal> workDaysByYear = new TreeMap<>();
        getWorkDaysByYear(dayLength, startDate, endDate, person)
            .forEach((year, workDays) -> workDaysByYear.put(year, applyDayLength(workDays, dayLength)));

        return workDaysByYear;
    }

    private SortedMap<Integer, BigDecimal> getWorkDaysByYear(DayLength dayLength, LocalDate startDate, LocalDate endDate, Person person) {

        final DateRange dateRange = new DateRange(startDate, endDate);
        requireCalculableDuration(dateRange);

        final Map<DateRange, WorkingTime> workingTimes = workingTimeService.getWorkingTimesByPersonAndDateRange(person, dateRange);
        final Map<LocalDate, DayLength> closedDayLengths = closedDayLengths(companyClosureService.getCompanyClosures(person.getIdAsPersonId(), startDate, endDate));
        return calculateWorkDaysByYear(dayLength, startDate, endDate, person, workingTimes, closedDayLengths);
    }

    /**
     * Batch variant of {@link #getWorkDaysCount(DayLength, LocalDate, LocalDate, Person)} for many applications.
     * <p>
     * The working times of all involved persons are loaded with a single query (instead of one query per
     * application), avoiding an N+1 query when the workdays of a whole list of applications are needed. Each
     * application's workdays are calculated for the application's own date range.
     *
     * @param applications to calculate the workdays for
     * @return the number of workdays per application
     */
    public Map<Application, BigDecimal> getWorkDaysCountForApplications(Collection<Application> applications) {
        return getWorkDaysCountForApplications(applications, null);
    }

    /**
     * Batch variant of {@link #getWorkDaysCount(DayLength, LocalDate, LocalDate, Person)} for many applications, where
     * the calculated period of each application is limited to (clipped to) the given date range.
     * <p>
     * The working times of all involved persons are loaded with a single query (instead of one query per
     * application), avoiding an N+1 query.
     *
     * @param applications        to calculate the workdays for
     * @param limitedToDateRange  the date range each application's period is clipped to
     * @return the number of workdays per application within the given date range
     */
    public Map<Application, BigDecimal> getWorkDaysCountForApplications(Collection<Application> applications, DateRange limitedToDateRange) {

        final Map<Application, BigDecimal> workDaysCountByApplication = new LinkedHashMap<>();
        batchWorkDaysByYear(applications, limitedToDateRange).forEach((application, workDaysByYear) -> {
            final BigDecimal workDays = workDaysByYear.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            workDaysCountByApplication.put(application, applyDayLength(workDays, application.getDayLength()));
        });

        return workDaysCountByApplication;
    }

    /**
     * Batch variant of {@link #getWorkDaysCountByYear(DayLength, LocalDate, LocalDate, Person)} for many applications.
     * <p>
     * The working times of all involved persons are loaded with a single query (instead of one query per
     * application), avoiding an N+1 query when the workdays of a whole list of applications are needed.
     *
     * @param applications to calculate the workdays for
     * @return the number of workdays per application, split by year and sorted by year
     */
    public Map<Application, SortedMap<Integer, BigDecimal>> getWorkDaysCountByYearForApplications(Collection<Application> applications) {

        final Map<Application, SortedMap<Integer, BigDecimal>> workDaysByYearByApplication = new LinkedHashMap<>();
        batchWorkDaysByYear(applications, null).forEach((application, rawWorkDaysByYear) -> {
            final SortedMap<Integer, BigDecimal> workDaysByYear = new TreeMap<>();
            rawWorkDaysByYear.forEach((year, workDays) -> workDaysByYear.put(year, applyDayLength(workDays, application.getDayLength())));
            workDaysByYearByApplication.put(application, workDaysByYear);
        });

        return workDaysByYearByApplication;
    }

    private Map<Application, SortedMap<Integer, BigDecimal>> batchWorkDaysByYear(Collection<Application> applications, @Nullable DateRange limitedToDateRange) {

        if (applications.isEmpty()) {
            return Map.of();
        }

        final List<Person> persons = applications.stream().map(Application::getPerson).distinct().toList();
        final Map<Person, List<WorkingTime>> workingTimesByPerson = workingTimeService.getByPersons(persons).stream()
            .collect(groupingBy(WorkingTime::getPerson));

        final LocalDate earliestStart = applications.stream().map(a -> clipStart(a.getStartDate(), limitedToDateRange)).min(LocalDate::compareTo).orElseThrow();
        final LocalDate latestEnd = applications.stream().map(a -> clipEnd(a.getEndDate(), limitedToDateRange)).max(LocalDate::compareTo).orElseThrow();
        final List<PersonId> personIds = persons.stream().map(Person::getIdAsPersonId).toList();
        final Map<PersonId, List<CompanyClosure>> closuresByPerson = companyClosureService.getCompanyClosures(personIds, earliestStart, latestEnd);

        final Map<Application, SortedMap<Integer, BigDecimal>> workDaysByYearByApplication = new LinkedHashMap<>();
        for (Application application : applications) {
            final LocalDate startDate = clipStart(application.getStartDate(), limitedToDateRange);
            final LocalDate endDate = clipEnd(application.getEndDate(), limitedToDateRange);
            final List<WorkingTime> personWorkingTimes = workingTimesByPerson.getOrDefault(application.getPerson(), List.of());
            final Map<DateRange, WorkingTime> workingTimes =
                WorkingTimeServiceImpl.workingTimesByDateRange(personWorkingTimes, new DateRange(startDate, endDate));
            final Map<LocalDate, DayLength> closedDayLengths = closedDayLengths(closuresByPerson.getOrDefault(application.getPerson().getIdAsPersonId(), List.of()));
            workDaysByYearByApplication.put(application,
                calculateWorkDaysByYear(application.getDayLength(), startDate, endDate, application.getPerson(), workingTimes, closedDayLengths));
        }

        return workDaysByYearByApplication;
    }

    private static LocalDate clipStart(LocalDate startDate, @Nullable DateRange limit) {
        if (limit == null || !limit.startDate().isAfter(startDate)) {
            return startDate;
        }
        return limit.startDate();
    }

    private static LocalDate clipEnd(LocalDate endDate, @Nullable DateRange limit) {
        if (limit == null || !limit.endDate().isBefore(endDate)) {
            return endDate;
        }
        return limit.endDate();
    }

    private SortedMap<Integer, BigDecimal> calculateWorkDaysByYear(DayLength dayLength, LocalDate startDate, LocalDate endDate, Person person, Map<DateRange, WorkingTime> workingTimes, Map<LocalDate, DayLength> closedDayLengthByDate) {

        if (workingTimes.isEmpty()) {
            throw new WorkDaysCountException("No working times found for user '" + person.getId()
                + "' in period " + startDate.format(ofPattern(DD_MM_YYYY)) + " - " + endDate.format(ofPattern(DD_MM_YYYY)));
        }

        // Build a map from date to WorkingTime for quick lookup
        final Map<LocalDate, WorkingTime> workingTimesByDate = getLocalDateWorkingTime(workingTimes);
        final Map<LocalDate, List<PublicHoliday>> publicHolidaysByDate = getPublicHolidaysByDate(workingTimes);

        final SortedMap<Integer, BigDecimal> workDaysByYear = new TreeMap<>();
        for (int year = startDate.getYear(); year <= endDate.getYear(); year++) {
            workDaysByYear.put(year, BigDecimal.ZERO);
        }

        LocalDate day = startDate;
        while (!day.isAfter(endDate)) {
            final WorkingTime workingTime = workingTimesByDate.get(day);
            if (workingTime == null) {
                day = day.plusDays(1);
                continue;
            }

            final List<PublicHoliday> publicHolidays = publicHolidaysByDate.getOrDefault(day, List.of());
            final BigDecimal holidayDuration = publicHolidays.stream()
                .map(PublicHoliday::getWorkingDuration)
                .findFirst()
                .orElse(BigDecimal.ONE);
            final DayLength closedDayLength = closedDayLengthByDate.getOrDefault(day, DayLength.ZERO);
            final BigDecimal duration = holidayDuration.min(closedDayLength.getInverse().getDuration());

            // a half day on the free half of a day is no work day at all, e.g. the morning of a morning closure
            final boolean onFreeHalf = dayLength.isHalfDay() && closedDayLength.covers(dayLength);
            if (!onFreeHalf) {
                final BigDecimal workingDuration = workingTime.getDayLengthForWeekDay(day.getDayOfWeek()).getDuration();
                workDaysByYear.merge(day.getYear(), duration.multiply(workingDuration), BigDecimal::add);
            }

            day = day.plusDays(1);
        }

        return workDaysByYear;
    }

    private static Map<LocalDate, DayLength> closedDayLengths(List<CompanyClosure> closures) {
        return closures.stream()
            .collect(toMap(CompanyClosure::date, CompanyClosure::dayLength));
    }

    private static BigDecimal applyDayLength(BigDecimal workDays, DayLength dayLength) {

        // work days < 1 day --> must not be divided, else an ArithmeticException is thrown
        if (workDays.compareTo(BigDecimal.ONE) < 0) {
            return workDays.setScale(1, UNNECESSARY);
        }

        return workDays.multiply(dayLength.getDuration()).setScale(1, UNNECESSARY);
    }

    private static @NonNull Map<LocalDate, WorkingTime> getLocalDateWorkingTime(Map<DateRange, WorkingTime> workingTimes) {
        final Map<LocalDate, WorkingTime> workingTimesByDate = new HashMap<>();
        workingTimes.forEach((key, value) -> key.iterator().forEachRemaining(localDate -> workingTimesByDate.put(localDate, value)));
        return workingTimesByDate;
    }

    private @NonNull Map<LocalDate, List<PublicHoliday>> getPublicHolidaysByDate(Map<DateRange, WorkingTime> workingTimes) {
        return workingTimes.entrySet().stream()
            .flatMap(entry -> publicHolidaysService.getPublicHolidays(
                    entry.getKey().startDate(),
                    entry.getKey().endDate(),
                    entry.getValue().getFederalState()
                ).stream()).collect(groupingBy(PublicHoliday::date));
    }
}
