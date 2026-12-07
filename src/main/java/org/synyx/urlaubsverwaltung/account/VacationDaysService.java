package org.synyx.urlaubsverwaltung.account;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendarService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static java.math.BigDecimal.ZERO;
import static java.time.temporal.TemporalAdjusters.firstDayOfYear;
import static java.time.temporal.TemporalAdjusters.lastDayOfYear;
import static java.util.Collections.max;
import static java.util.Collections.min;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.reducing;
import static java.util.stream.Collectors.toMap;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.activeStatuses;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.isOnFreeHalf;


/**
 * Provides calculation of used / left vacation days.
 */
@Service
public class VacationDaysService {

    private final WorkingTimeCalendarService workingTimeCalendarService;
    private final ApplicationService applicationService;
    private final Clock clock;

    @Autowired
    VacationDaysService(
        WorkingTimeCalendarService workingTimeCalendarService,
        ApplicationService applicationService,
        Clock clock
    ) {
        this.workingTimeCalendarService = workingTimeCalendarService;
        this.applicationService = applicationService;
        this.clock = clock;
    }

    /**
     * Calculates the total number of days that are left to be used for applying for leave.
     *
     * <p>NOTE: The calculation depends on the current date. If it's before the expiry date, the left remaining vacation days are
     * relevant for calculation and if it's after the expiry date, only the not expiring remaining vacation days are relevant for
     * calculation.</p>
     *
     * @param account {@link Account}
     * @return total number of left vacation days
     */
    BigDecimal getTotalLeftVacationDays(Account account) {
        return getTotalLeftVacationDays(account, LocalDate.now(clock));
    }

    /**
     * Calculates the total number of days that are left at the end of the year of the account, which is what carries
     * over into the next year. Remaining vacation days that expire within the year are not part of it, independent of today.
     *
     * @param account {@link Account}
     * @return total number of left vacation days on the last day of the year of the account
     */
    BigDecimal getTotalLeftVacationDaysAtEndOfYear(Account account) {
        return getTotalLeftVacationDays(account, Year.of(account.getYear()).atDay(1).with(lastDayOfYear()));
    }

    /**
     * Same as {@link #getTotalLeftVacationDaysAtEndOfYear(Account)} for several accounts of the year at once.
     *
     * @param accounts accounts of the given year
     * @param year     year of the accounts
     * @return the total number of left vacation days on the last day of the year per account
     */
    Map<Account, BigDecimal> getTotalLeftVacationDaysAtEndOfYear(List<Account> accounts, Year year) {
        final LocalDate lastDayOfYear = year.atDay(1).with(lastDayOfYear());
        return getVacationDaysLeft(accounts, year).values().stream()
            .collect(toMap(HolidayAccountVacationDays::account, left -> left.vacationDaysYear()
                .getLeftVacationDays(lastDayOfYear, left.account().doRemainingVacationDaysExpire(), left.account().getExpiryDate())));
    }

    private BigDecimal getTotalLeftVacationDays(Account account, LocalDate date) {
        return getVacationDaysLeft(List.of(account), Year.of(account.getYear()))
            .get(account)
            .vacationDaysYear()
            .getLeftVacationDays(date, account.doRemainingVacationDaysExpire(), account.getExpiryDate());
    }

    /**
     * @param holidayAccounts {@link Account} to determine configured expiryDate of {@link Application}s
     * @param year            year to calculate left vacation days for.
     * @return {@link HolidayAccountVacationDays} for every passed {@link Account}. {@link Account}s with no used vacation are included.
     * @throws IllegalArgumentException when dateRange is over one year.
     */
    public Map<Account, HolidayAccountVacationDays> getVacationDaysLeft(List<Account> holidayAccounts, Year year) {
        return getVacationDaysLeft(holidayAccounts, year, List.of());
    }

    /**
     * This version of the method also considers the account for next year,
     * so that it can adjust for vacation days carried over from this year to the next and then used there
     * (reducing the amount available in this year accordingly)
     *
     * @param holidayAccounts         {@link Account} to determine configured expiryDate of {@link Application}s
     * @param year                    year to calculate left vacation days for.
     * @param holidayAccountsNextYear to calculate the vacation days that are already used next year
     * @return {@link HolidayAccountVacationDays} for every passed {@link Account}. {@link Account}s with no used vacation are included.
     * @throws IllegalArgumentException when dateRange is over one year.
     */
    public Map<Account, HolidayAccountVacationDays> getVacationDaysLeft(List<Account> holidayAccounts, Year year, List<Account> holidayAccountsNextYear) {

        final LocalDate startDate = year.atDay(1);
        final LocalDate endDate = startDate.with(lastDayOfYear());

        return getVacationDaysLeft(holidayAccounts, new DateRange(startDate, endDate), holidayAccountsNextYear);
    }

    /**
     * Same as {@link #getVacationDaysLeft(List, Year, List)}, but the application with the given id does not count as used.
     * Checking an edited application needs the vacation days left without its saved version.
     *
     * @param applicationId           id of the application that must not count as used, {@code null} counts every application
     * @param holidayAccounts         {@link Account} to determine configured expiryDate of {@link Application}s
     * @param year                    year to calculate left vacation days for.
     * @param holidayAccountsNextYear to calculate the vacation days that are already used next year
     * @return {@link HolidayAccountVacationDays} for every passed {@link Account}. {@link Account}s with no used vacation are included.
     */
    public Map<Account, HolidayAccountVacationDays> getVacationDaysLeftIgnoring(Long applicationId, List<Account> holidayAccounts, Year year, List<Account> holidayAccountsNextYear) {

        final LocalDate startDate = year.atDay(1);
        final LocalDate endDate = startDate.with(lastDayOfYear());

        return getVacationDaysLeft(holidayAccounts, new DateRange(startDate, endDate), holidayAccountsNextYear, application -> !application.getId().equals(applicationId));
    }

    /**
     * @param holidayAccounts {@link Account} to determine configured expiryDate of {@link Application}s
     * @param dateRange       date range to calculate left vacation days for. must be within a year.
     * @return {@link HolidayAccountVacationDays} for every passed {@link Account}. {@link Account}s with no used vacation are included.
     * @throws IllegalArgumentException when dateRange is over one year.
     */
    public Map<Account, HolidayAccountVacationDays> getVacationDaysLeft(List<Account> holidayAccounts, DateRange dateRange) {
        return getVacationDaysLeft(holidayAccounts, dateRange, List.of());
    }

    /**
     * This version of the method also considers the account for next year,
     * so that it can adjust for vacation days carried over from this year to the next and then used there
     * (reducing the amount available in this year accordingly)
     *
     * @param holidayAccounts         {@link Account} to determine configured expiryDate of {@link Application}s
     * @param dateRange               date range to calculate left vacation days for. must be within a year.
     * @param holidayAccountsNextYear to calculate the vacation days that are already used next year
     * @return {@link HolidayAccountVacationDays} for every passed {@link Account}. {@link Account}s with no used vacation are included.
     * @throws IllegalArgumentException when dateRange is over one year.
     */
    public Map<Account, HolidayAccountVacationDays> getVacationDaysLeft(
        List<Account> holidayAccounts,
        DateRange dateRange,
        List<Account> holidayAccountsNextYear
    ) {
        return getVacationDaysLeft(holidayAccounts, dateRange, holidayAccountsNextYear, application -> true);
    }

    private Map<Account, HolidayAccountVacationDays> getVacationDaysLeft(
        List<Account> holidayAccounts,
        DateRange dateRange,
        List<Account> holidayAccountsNextYear,
        Predicate<Application> countsAsUsed
    ) {
        final LocalDate from = dateRange.startDate();
        final List<Account> holidayAccountsForYear = holidayAccounts.stream().filter(account -> account.getYear() == from.getYear()).toList();
        final List<Person> persons = holidayAccountsForYear.stream().map(Account::getPerson).toList();
        final Map<Person, WorkingTimeCalendar> workingTimeCalendars = workingTimeCalendarService.getWorkingTimesByPersons(persons, Year.of(from.getYear()));

        return getVacationDaysLeft(holidayAccounts, dateRange, holidayAccountsNextYear, workingTimeCalendars, countsAsUsed);
    }

    /**
     * Same as {@link #getVacationDaysLeft(List, DateRange, List)}, but for callers that already hold the
     * {@link WorkingTimeCalendar} of every person involved. Pass it in to avoid recomputing the very same
     * day-by-day calendar a second time.
     *
     * @param holidayAccounts             {@link Account} to determine configured expiryDate of {@link Application}s
     * @param dateRange                   date range to calculate left vacation days for. must be within a year.
     * @param holidayAccountsNextYear     to calculate the vacation days that are already used next year
     * @param workingTimeCalendarsByPerson pre-computed calendar, must cover every person of {@code holidayAccounts}
     * @return {@link HolidayAccountVacationDays} for every passed {@link Account}. {@link Account}s with no used vacation are included.
     * @throws IllegalArgumentException when dateRange is over one year.
     */
    public Map<Account, HolidayAccountVacationDays> getVacationDaysLeft(
        List<Account> holidayAccounts,
        DateRange dateRange,
        List<Account> holidayAccountsNextYear,
        Map<Person, WorkingTimeCalendar> workingTimeCalendarsByPerson
    ) {
        return getVacationDaysLeft(holidayAccounts, dateRange, holidayAccountsNextYear, workingTimeCalendarsByPerson, application -> true);
    }

    private Map<Account, HolidayAccountVacationDays> getVacationDaysLeft(
        List<Account> holidayAccounts,
        DateRange dateRange,
        List<Account> holidayAccountsNextYear,
        Map<Person, WorkingTimeCalendar> workingTimeCalendarsByPerson,
        Predicate<Application> countsAsUsed
    ) {

        final LocalDate from = dateRange.startDate();
        final LocalDate to = dateRange.endDate();

        if (to.getYear() != from.getYear()) {
            throw new IllegalArgumentException("date range must be in the same year but was from=%s to=%s".formatted(from, to));
        }

        final List<Account> holidayAccountsForYear = holidayAccounts.stream().filter(account -> account.getYear() == from.getYear()).toList();
        final Map<Person, BigDecimal> usedRemainingVacationDaysNextYear = getUsedRemainingVacationDays(holidayAccountsNextYear, Year.of(from.getYear() + 1));
        return getUsedVacationDays(holidayAccountsForYear, dateRange, workingTimeCalendarsByPerson, countsAsUsed).entrySet().stream()
            .map(entry -> {
                final Account account = entry.getKey();

                final UsedVacationDaysTuple usedVacationDaysTuple = entry.getValue();
                final UsedVacationDaysYear usedVacationDaysYear = usedVacationDaysTuple.usedVacationDaysYear();
                final BigDecimal vacationDaysUsedNextYear = usedRemainingVacationDaysNextYear.getOrDefault(account.getPerson(), ZERO);

                final BigDecimal vacationDays = account.getActualVacationDays();
                final BigDecimal remainingVacationDays = account.getRemainingVacationDays();

                // independent of today: days after the expiry date can only use the not expiring remaining vacation days
                final BigDecimal remainingVacationDaysNotExpiring = account.doRemainingVacationDaysExpire()
                    ? account.getRemainingVacationDaysNotExpiring()
                    : remainingVacationDays;

                final VacationDaysLeft vacationDaysLeftYear = VacationDaysLeft.builder()
                    .withAnnualVacation(vacationDays)
                    .withRemainingVacation(remainingVacationDays)
                    .notExpiring(remainingVacationDaysNotExpiring)
                    .forUsedVacationDaysBeforeExpiry(usedVacationDaysYear.usedVacationDaysBeforeExpiryDate())
                    .forUsedVacationDaysAfterExpiry(usedVacationDaysYear.usedVacationDaysAfterExpiryDate())
                    .withVacationDaysUsedNextYear(vacationDaysUsedNextYear)
                    .build();

                final UsedVacationDaysDateRange usedVacationDaysDateRange = usedVacationDaysTuple.usedVacationDaysDateRange();
                final VacationDaysLeft vacationDaysLeftDateRange = VacationDaysLeft.builder()
                    .withAnnualVacation(vacationDays)
                    .withRemainingVacation(remainingVacationDays)
                    .notExpiring(remainingVacationDaysNotExpiring)
                    .forUsedVacationDaysBeforeExpiry(usedVacationDaysDateRange.usedVacationDaysBeforeExpiryDate())
                    .forUsedVacationDaysAfterExpiry(usedVacationDaysDateRange.usedVacationDaysAfterExpiryDate())
                    .withVacationDaysUsedNextYear(vacationDaysUsedNextYear)
                    .build();

                return new HolidayAccountVacationDays(account, vacationDaysLeftYear, vacationDaysLeftDateRange);
            })
            .collect(toMap(HolidayAccountVacationDays::account, identity()));
    }

    /**
     * Calculates the used remaining vacation days based on the given account information
     *
     * @param account to calculate used remaining vacation days of the year of the account
     * @return the used remaining vacation days
     */
    BigDecimal getUsedRemainingVacationDays(Account account) {
        return getUsedRemainingVacationDays(List.of(account), Year.of(account.getYear())).getOrDefault(account.getPerson(), ZERO);
    }

    /**
     * Calculates the used remaining vacation days of all accounts of the year at once, so the used vacation days are
     * looked up once for all persons instead of once per person.
     *
     * @param accounts accounts of any year, only the first one of a person in the given year counts
     * @param year     year of the accounts to calculate the used remaining vacation days of
     * @return the used remaining vacation days per person, persons without remaining vacation days are missing
     */
    private Map<Person, BigDecimal> getUsedRemainingVacationDays(List<Account> accounts, Year year) {

        final List<Account> withRemainingVacationDays = accounts.stream()
            .filter(account -> account.getYear() == year.getValue())
            .collect(toMap(Account::getPerson, identity(), (first, second) -> first, LinkedHashMap::new))
            .values().stream()
            .filter(account -> account.getRemainingVacationDays().signum() > 0)
            .toList();
        if (withRemainingVacationDays.isEmpty()) {
            return Map.of();
        }

        final Map<Account, HolidayAccountVacationDays> leftByAccount = getVacationDaysLeft(withRemainingVacationDays, year);
        return withRemainingVacationDays.stream()
            .collect(toMap(Account::getPerson, account -> usedRemainingVacationDays(account, leftByAccount.get(account).vacationDaysYear())));
    }

    private static BigDecimal usedRemainingVacationDays(Account account, VacationDaysLeft left) {

        final BigDecimal usedVacationDays = account.getActualVacationDays()
            .add(account.getRemainingVacationDays())
            .subtract(left.getVacationDays())
            .subtract(left.getRemainingVacationDays());

        final BigDecimal notUsedVacationDays = usedVacationDays.subtract(account.getActualVacationDays());

        return notUsedVacationDays.signum() > 0 ? notUsedVacationDays : ZERO;
    }

    private Map<Account, UsedVacationDaysTuple> getUsedVacationDays(
        List<Account> holidayAccounts,
        DateRange dateRange,
        Map<Person, WorkingTimeCalendar> workingTimeCalendarsByPerson,
        Predicate<Application> countsAsUsed
    ) {

        final LocalDate firstDayOfYear = dateRange.startDate().with(firstDayOfYear());
        final LocalDate lastDayOfYear = dateRange.endDate().with(lastDayOfYear());

        final List<Person> persons = holidayAccounts.stream().map(Account::getPerson).distinct().toList();
        final List<Application> applicationsTouchingDateRange = applicationService.getForStatesAndPerson(activeStatuses(), persons, firstDayOfYear, lastDayOfYear).stream()
            .filter(countsAsUsed)
            .toList();

        return getUsedVacationDaysBetweenTwoMilestones(holidayAccounts, applicationsTouchingDateRange, dateRange, workingTimeCalendarsByPerson);
    }

    private Map<Account, UsedVacationDaysTuple> getUsedVacationDaysBetweenTwoMilestones(
        List<Account> holidayAccounts,
        List<Application> applications,
        DateRange dateRange,
        Map<Person, WorkingTimeCalendar> workingTimeCalendarsByPerson
    ) {

        final Map<Person, List<Application>> applicationsByPerson = applications.stream()
            .filter(application -> application.getVacationType().getCategory().equals(HOLIDAY))
            .collect(groupingBy(Application::getPerson));

        // check persons actual working time for the applicationForLeave.
        // the returned working time is the duration of usedVacationDays.
        // e.g. working time: MONDAY=FULL TUESDAY=FULL WEDNESDAY=ZERO THURSDAY=FULL FRIDAY=FULL
        //      application for a full week -> 4 used vacation days
        return holidayAccounts.stream().flatMap(holidayAccount -> {
            final Person person = holidayAccount.getPerson();

            if (applicationsByPerson.containsKey(person)) {
                final WorkingTimeCalendar workingTimeCalendar = workingTimeCalendarsByPerson.get(person);
                return applicationsByPerson.get(person).stream()
                    .map(application -> usedVacationDaysForApplication(holidayAccount, application, dateRange, workingTimeCalendar))
                    .map(usedVacationDays -> Map.entry(holidayAccount, usedVacationDays));
            }

            // person has no applied applicationForLeaves -> zero used vacation days
            return Stream.of(Map.entry(holidayAccount, UsedVacationDaysTuple.identity()));
        }).collect(groupingBy(
            // group by account
            Entry::getKey,
            // and summarize used vacation days of the account's applications
            reducing(UsedVacationDaysTuple.identity(), Entry::getValue, Addable::add)
        ));
    }

    private UsedVacationDaysTuple usedVacationDaysForApplication(
        Account holidayAccount,
        Application application,
        DateRange dateRange,
        WorkingTimeCalendar workingTimeCalendar
    ) {

        final LocalDate holidayAccountValidFrom = holidayAccount.getValidFrom();
        final LocalDate holidayAccountExpiryDate = holidayAccount.getExpiryDate();
        final LocalDate lastDayBeforeExpiryDate = holidayAccountExpiryDate.minusDays(1);

        final LocalDate applicationStartOrFirstDayOfYear = max(List.of(application.getStartDate(), holidayAccountValidFrom.with(firstDayOfYear())));
        final LocalDate applicationEndOrLastDayOfYear = min(List.of(application.getEndDate(), holidayAccountValidFrom.with(lastDayOfYear())));

        final LocalDate applicationStartOrFirstDayOfYearOrFrom = max(List.of(applicationStartOrFirstDayOfYear, dateRange.startDate()));
        final LocalDate applicationEndOrLastDayOfYearOrTo = min(List.of(applicationEndOrLastDayOfYear, dateRange.endDate()));

        // use vacation days scoped to from/to date range
        final BigDecimal dateRangeWorkDaysCountBeforeExpiryDate;
        final BigDecimal dateRangeWorkDaysCountAfterExpiryDate;
        if (applicationStartOrFirstDayOfYearOrFrom.isBefore(holidayAccountExpiryDate)) {
            final LocalDate dateRangeStartAfterExpiryDate = max(List.of(applicationStartOrFirstDayOfYearOrFrom, holidayAccountExpiryDate));
            final LocalDate dateRangeEndBeforeExpiryDate = min(List.of(applicationEndOrLastDayOfYearOrTo, lastDayBeforeExpiryDate));

            dateRangeWorkDaysCountBeforeExpiryDate = workingTimeCalendar.workingTime(applicationStartOrFirstDayOfYearOrFrom, dateRangeEndBeforeExpiryDate);
            dateRangeWorkDaysCountAfterExpiryDate = workingTimeCalendar.workingTime(dateRangeStartAfterExpiryDate, applicationEndOrLastDayOfYearOrTo);
        } else {
            dateRangeWorkDaysCountBeforeExpiryDate = ZERO;
            dateRangeWorkDaysCountAfterExpiryDate = workingTimeCalendar.workingTime(applicationStartOrFirstDayOfYearOrFrom, applicationEndOrLastDayOfYearOrTo);
        }

        final WorkingTimeCalendar.WorkingDayInformation workingDayInformation = workingTimeCalendar.workingDays().get(application.getStartDate());

        final UsedVacationDaysDateRange dateRangeUsedVacationDays = new UsedVacationDaysDateRange(
            usedDays(application, workingDayInformation, dateRangeWorkDaysCountBeforeExpiryDate),
            usedDays(application, workingDayInformation, dateRangeWorkDaysCountAfterExpiryDate));

        // use vacation days considering full year
        final BigDecimal yearWorkDaysCountBeforeExpiry;
        final BigDecimal yearWorkDaysCountAfterExpiry;
        if (applicationStartOrFirstDayOfYear.isBefore(holidayAccountExpiryDate)) {
            yearWorkDaysCountBeforeExpiry = workingTimeCalendar.workingTime(applicationStartOrFirstDayOfYear, min(List.of(application.getEndDate(), lastDayBeforeExpiryDate)));
            yearWorkDaysCountAfterExpiry = workingTimeCalendar.workingTime(max(List.of(application.getStartDate(), holidayAccountExpiryDate)), applicationEndOrLastDayOfYear);
        } else {
            yearWorkDaysCountBeforeExpiry = ZERO;
            yearWorkDaysCountAfterExpiry = workingTimeCalendar.workingTime(applicationStartOrFirstDayOfYear, applicationEndOrLastDayOfYear);
        }

        final UsedVacationDaysYear yearUsedVacationDays = new UsedVacationDaysYear(
            usedDays(application, workingDayInformation, yearWorkDaysCountBeforeExpiry),
            usedDays(application, workingDayInformation, yearWorkDaysCountAfterExpiry));

        return new UsedVacationDaysTuple(dateRangeUsedVacationDays, yearUsedVacationDays);
    }

    private BigDecimal usedDays(Application application, WorkingTimeCalendar.WorkingDayInformation workingDayInformation, BigDecimal workDays) {
        if (isOnFreeHalf(application, workingDayInformation)) {
            return ZERO;
        }
        if (application.getDayLength().isHalfDay() && workingDayInformation != null && !workingDayInformation.hasHalfDayOff()) {
            // halfDay application is only possible for one localDate.
            // so we can safely divide the calculated workDays by 2.
            return divideBy2(workDays);
        }
        return workDays;
    }

    private BigDecimal divideBy2(BigDecimal value) {
        return value.divide(BigDecimal.valueOf(2), 2, RoundingMode.CEILING);
    }

    private interface Addable<T> {
        T add(T toAdd);
    }

    private record UsedVacationDaysTuple(
        UsedVacationDaysDateRange usedVacationDaysDateRange,
        UsedVacationDaysYear usedVacationDaysYear
    ) implements Addable<UsedVacationDaysTuple> {

        @Override
        public UsedVacationDaysTuple add(UsedVacationDaysTuple toAdd) {
            return new UsedVacationDaysTuple(
                usedVacationDaysDateRange.add(toAdd.usedVacationDaysDateRange),
                usedVacationDaysYear.add(toAdd.usedVacationDaysYear)
            );
        }

        static UsedVacationDaysTuple identity() {
            return new UsedVacationDaysTuple(new UsedVacationDaysDateRange(ZERO, ZERO), new UsedVacationDaysYear(ZERO, ZERO));
        }
    }

    private record UsedVacationDaysYear(
        BigDecimal usedVacationDaysBeforeExpiryDate,
        BigDecimal usedVacationDaysAfterExpiryDate
    ) implements Addable<UsedVacationDaysYear> {

        @Override
        public UsedVacationDaysYear add(UsedVacationDaysYear toAdd) {
            return new UsedVacationDaysYear(
                usedVacationDaysBeforeExpiryDate.add(toAdd.usedVacationDaysBeforeExpiryDate),
                usedVacationDaysAfterExpiryDate.add(toAdd.usedVacationDaysAfterExpiryDate)
            );
        }
    }

    private record UsedVacationDaysDateRange(
        BigDecimal usedVacationDaysBeforeExpiryDate,
        BigDecimal usedVacationDaysAfterExpiryDate
    ) implements Addable<UsedVacationDaysDateRange> {

        @Override
        public UsedVacationDaysDateRange add(UsedVacationDaysDateRange toAdd) {
            return new UsedVacationDaysDateRange(
                usedVacationDaysBeforeExpiryDate.add(toAdd.usedVacationDaysBeforeExpiryDate),
                usedVacationDaysAfterExpiryDate.add(toAdd.usedVacationDaysAfterExpiryDate)
            );
        }
    }
}
