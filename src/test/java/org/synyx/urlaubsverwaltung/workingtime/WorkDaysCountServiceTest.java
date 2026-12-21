package org.synyx.urlaubsverwaltung.workingtime;

import de.focus_shift.jollyday.core.HolidayCalendar;
import de.focus_shift.jollyday.core.HolidayManager;
import de.focus_shift.jollyday.core.ManagerParameters;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosure;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.publicholiday.PublicHolidaysServiceImpl;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.lenient;
import static java.math.BigDecimal.TEN;
import static java.math.BigDecimal.ZERO;
import static java.time.DayOfWeek.FRIDAY;
import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.SATURDAY;
import static java.time.DayOfWeek.THURSDAY;
import static java.time.DayOfWeek.TUESDAY;
import static java.time.DayOfWeek.WEDNESDAY;
import static java.time.Month.APRIL;
import static java.time.Month.DECEMBER;
import static java.time.Month.JANUARY;
import static java.time.Month.MAY;
import static java.time.Month.NOVEMBER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.workingtime.FederalState.GERMANY_BADEN_WUERTTEMBERG;
import static org.synyx.urlaubsverwaltung.workingtime.FederalState.GERMANY_BAYERN;

@ExtendWith(MockitoExtension.class)
class WorkDaysCountServiceTest {

    private static final MonthDay CHRISTMAS_EVE = MonthDay.of(DECEMBER, 24);
    private static final MonthDay NEW_YEARS_EVE = MonthDay.of(DECEMBER, 31);

    private WorkDaysCountService sut;

    @Mock
    private WorkingTimeService workingTimeService;
    @Mock
    private CompanyClosureService companyClosureService;

    @BeforeEach
    void setUp() {
        final PublicHolidaysServiceImpl publicHolidaysService = new PublicHolidaysServiceImpl(Map.of("de", getHolidayManager()));
        sut = new WorkDaysCountService(publicHolidaysService, workingTimeService, companyClosureService);
    }

    /**
     * The default company closures of a tenant: 24.12. and 31.12. closed in the afternoon.
     */
    private void withDefaultCompanyClosures() {
        lenient().when(companyClosureService.getCompanyClosures(any(PersonId.class), any(LocalDate.class), any(LocalDate.class)))
            .thenAnswer(invocation -> defaultCompanyClosures(invocation.getArgument(1), invocation.getArgument(2)));
        lenient().when(companyClosureService.getCompanyClosures(anyCollection(), any(LocalDate.class), any(LocalDate.class))).thenAnswer(invocation -> {
            final Collection<PersonId> personIds = invocation.getArgument(0);
            final List<CompanyClosure> closures = defaultCompanyClosures(invocation.getArgument(1), invocation.getArgument(2));
            return personIds.stream().collect(toMap(identity(), personId -> closures));
        });
    }

    private static List<CompanyClosure> defaultCompanyClosures(LocalDate from, LocalDate to) {
        return new DateRange(from, to).stream()
            .filter(WorkDaysCountServiceTest::isDefaultCompanyClosure)
            .map(WorkDaysCountServiceTest::defaultCompanyClosure)
            .toList();
    }

    private static boolean isDefaultCompanyClosure(LocalDate date) {
        final MonthDay monthDay = MonthDay.from(date);
        return monthDay.equals(CHRISTMAS_EVE) || monthDay.equals(NEW_YEARS_EVE);
    }

    private static CompanyClosure defaultCompanyClosure(LocalDate date) {
        final String name = MonthDay.from(date).equals(CHRISTMAS_EVE) ? "Heiligabend" : "Silvester";
        return new CompanyClosure(date, NOON, locale -> name);
    }

    @Test
    void companyClosureNoonCountsHalfDay() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate day = LocalDate.of(2026, DECEMBER, 24);
        final WorkingTime workingTime = createWorkingTime(person, day, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(day, day), workingTime));
        when(companyClosureService.getCompanyClosures(person.getIdAsPersonId(), day, day)).thenReturn(List.of(new CompanyClosure(day, NOON, locale -> "Heiligabend")));

        assertThat(sut.getWorkDaysCount(FULL, day, day, person)).isEqualByComparingTo(new BigDecimal("0.5"));
    }

    @Test
    void halfDayOnTheClosedHalfOfACompanyClosureCountsNothing() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate day = LocalDate.of(2026, DECEMBER, 23);
        final WorkingTime workingTime = createWorkingTime(person, day, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(day, day), workingTime));
        when(companyClosureService.getCompanyClosures(person.getIdAsPersonId(), day, day)).thenReturn(List.of(new CompanyClosure(day, NOON, locale -> "Closure")));

        assertThat(sut.getWorkDaysCount(NOON, day, day, person)).isEqualByComparingTo(ZERO);
        assertThat(sut.getWorkDaysCount(MORNING, day, day, person)).isEqualByComparingTo(new BigDecimal("0.5"));
    }

    @Test
    void halfDayApplicationOnTheClosedHalfOfACompanyClosureCountsNothing() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate day = LocalDate.of(2026, DECEMBER, 23);
        final Application application = application(person, day, day, MORNING);
        final WorkingTime workingTime = createWorkingTime(person, day, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getByPersons(List.of(person))).thenReturn(List.of(workingTime));
        when(companyClosureService.getCompanyClosures(List.of(person.getIdAsPersonId()), day, day)).thenReturn(Map.of(person.getIdAsPersonId(), List.of(new CompanyClosure(day, MORNING, locale -> "Closure"))));

        assertThat(sut.getWorkDaysCountForApplications(List.of(application)).get(application)).isEqualByComparingTo(ZERO);
        assertThat(sut.getWorkDaysCountByYearForApplications(List.of(application)).get(application).get(2026)).isEqualByComparingTo(ZERO);
    }

    @Test
    void holidayAndClosureOnSameDayCountOnce() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate day = LocalDate.of(2026, DECEMBER, 25);
        final WorkingTime workingTime = createWorkingTime(person, day, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(day, day), workingTime));
        when(companyClosureService.getCompanyClosures(person.getIdAsPersonId(), day, day)).thenReturn(List.of(new CompanyClosure(day, NOON, locale -> "Closure")));

        assertThat(sut.getWorkDaysCount(FULL, day, day, person)).isEqualByComparingTo(ZERO);
    }

    @Test
    void getWorkDaysWithPublicHolidaysAndBothOnWeekend() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2010, DECEMBER, 17);
        final LocalDate endDate = LocalDate.of(2010, DECEMBER, 31);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        // Testing for 2010: 17.12. is Friday, 31.12. is Friday
        // between these dates:
        //   Public Holidays : 2 (25., 26.) and 2*0.5 (24., 31.) => 3
        //   Weekends : 2 (18-19 and 25-26 - already public holidays)) => 2
        // total days: 15
        // netto days: 10 (considering public holidays and weekends)
        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(TEN);
    }

    @Test
    void getWorkDaysWithPublicHolidaysAndOneOnWeekend() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2009, DECEMBER, 17);
        final LocalDate endDate = LocalDate.of(2009, DECEMBER, 31);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        // Testing for 2009: 17.12. is Thursday, 31.12. ist Thursday
        // between these dates:
        //   Public Holidays : 2 (25., 26.) and 2*0.5 (24., 31.) => 3
        //   Weekends : 2 (19-20 and 26-27 - one is already public holidays)) => 3
        // total days: 15
        // netto days: 9 (considering public holidays and weekends)
        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(9));
    }

    @Test
    void getWorkDaySkipsDayNotCoveredByAnyWorkingTime() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        // Mon Jan 8 to Fri Jan 12, 2024
        final LocalDate startDate = LocalDate.of(2024, JANUARY, 8);
        final LocalDate endDate = LocalDate.of(2024, JANUARY, 12);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        // Wed Jan 10 intentionally not covered by any DateRange
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class)))
            .thenReturn(Map.of(
                new DateRange(startDate, LocalDate.of(2024, JANUARY, 9)), workingTime,
                new DateRange(LocalDate.of(2024, JANUARY, 11), endDate), workingTime
            ));

        // Mon, Tue, (Wed skipped — no WorkingTime), Thu, Fri = 4
        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(4));
    }

    @Test
    void getWorkDaysWithMultipleWorkingTimesOverOneAbsence() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2022, JANUARY, 10);
        final LocalDate midDate = LocalDate.of(2022, JANUARY, 17);
        final LocalDate endDate = LocalDate.of(2022, JANUARY, 23);

        final WorkingTime workingTimeFullWeek = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        final WorkingTime workingTimeHalfWeek = createWorkingTime(person, midDate, MONDAY, TUESDAY, WEDNESDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class)))
            .thenReturn(Map.of(
                new DateRange(startDate, midDate.minusDays(1)), workingTimeFullWeek,
                new DateRange(midDate, endDate), workingTimeHalfWeek
            ));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(8));
    }

    @Test
    void getWorkDaysWithMultipleWorkingTimesAndDifferentFederalStates() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        // Period: Dec 20, 2023 (Wednesday) - Jan 5, 2024 (Friday)
        final LocalDate startDate = LocalDate.of(2023, DECEMBER, 20);
        final LocalDate midDate = LocalDate.of(2024, JANUARY, 1);
        final LocalDate endDate = LocalDate.of(2024, JANUARY, 5);

        // First period: Baden-Wuerttemberg (Dec 20, 2023 - Dec 31, 2023)
        final WorkingTime workingTimeBW = new WorkingTime(person, startDate, GERMANY_BADEN_WUERTTEMBERG, false);
        workingTimeBW.setWorkingDays(List.of(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY), FULL);

        // Second period: Bayern (Jan 1, 2024 - Jan 5, 2024)
        final WorkingTime workingTimeBY = new WorkingTime(person, midDate, GERMANY_BAYERN, false);
        workingTimeBY.setWorkingDays(List.of(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY), FULL);

        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class)))
            .thenReturn(Map.of(
                new DateRange(startDate, midDate.minusDays(1)), workingTimeBW,
                new DateRange(midDate, endDate), workingTimeBY
            ));

        // BW period (Dec 20-31, 2023):
        //   Wed 20: workday (1)
        //   Thu 21: workday (1)
        //   Fri 22: workday (1)
        //   Sat 23: weekend, skipped
        //   Sun 24: weekend, skipped (Christmas Eve falls on Sunday)
        //   Mon 25: Christmas 1st day - public holiday => 0 workdays
        //   Tue 26: Christmas 2nd day - public holiday => 0 workdays
        //   Wed 27: workday (1)
        //   Thu 28: workday (1)
        //   Fri 29: workday (1)
        //   Sat 30: weekend, skipped
        //   Sun 31: weekend, skipped (New Years Eve falls on Sunday)
        //   BW subtotal: 6
        //
        // BY period (Jan 1-5, 2024):
        //   Mon 1: New Year - full public holiday => 0 workdays
        //   Tue 2: workday (1)
        //   Wed 3: workday (1)
        //   Thu 4: workday (1)
        //   Fri 5: workday (1)
        //   BY subtotal: 4
        //
        // Total: 6 + 4 = 10

        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(10));
    }

    @Test
    void getWorkDaysWithHalfDayMorning() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2011, JANUARY, 4);
        final LocalDate endDate = LocalDate.of(2011, JANUARY, 4);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(MORNING, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(0.5));
    }

    @Test
    void getWorkDaysWithHalfDaysMorning() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2011, JANUARY, 4);
        final LocalDate endDate = LocalDate.of(2011, JANUARY, 8);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(MORNING, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(1.5));
    }

    @Test
    void getWorkDaysWithHalfDayNoon() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2011, JANUARY, 4);
        final LocalDate endDate = LocalDate.of(2011, JANUARY, 4);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(NOON, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(0.5));
    }

    @Test
    void getWorkDaysWithHalfDaysNoon() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2011, JANUARY, 4);
        final LocalDate endDate = LocalDate.of(2011, JANUARY, 8);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));


        final BigDecimal workDaysCount = sut.getWorkDaysCount(NOON, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(1.5));
    }

    @Test
    void getWorkDaysWithSundayToSaturday() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        // start date is Sunday, end date Saturday
        final LocalDate startDate = LocalDate.of(2011, JANUARY, 2);
        final LocalDate endDate = LocalDate.of(2011, JANUARY, 8);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(4));
    }

    @Test
    void getWorkDaysWithPublicHolidaysOverLabourDay() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        // Labour Day (1st May)
        final LocalDate startDate = LocalDate.of(2009, APRIL, 27);
        final LocalDate endDate = LocalDate.of(2009, MAY, 2);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(4));
    }

    @Test
    void getWorkDaysWithPublicHolidaysOverYears() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        // start date and end date are not in the same year
        final LocalDate startDate = LocalDate.of(2011, DECEMBER, 26);
        final LocalDate endDate = LocalDate.of(2012, JANUARY, 15);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(13));
    }

    @Test
    void testGetWorkDaysForTeilzeitPersons() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);

        final LocalDate startDate = LocalDate.of(2013, DECEMBER, 16);
        final LocalDate endDate = LocalDate.of(2013, DECEMBER, 31);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, WEDNESDAY, FRIDAY, SATURDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(8));
    }

    @Test
    void testGetWorkDaysForVollzeitPersons() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2013, DECEMBER, 16);
        final LocalDate endDate = LocalDate.of(2013, DECEMBER, 31);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(9));
    }

    @Test
    void testGetWorkDaysHalfDay() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);

        // monday
        final LocalDate startDate = LocalDate.of(2013, NOVEMBER, 25);
        final LocalDate endDate = LocalDate.of(2013, NOVEMBER, 25);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(MORNING, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(0.5));
    }

    @Test
    void testGetWorkDaysZero() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);

        // saturday
        final LocalDate startDate = LocalDate.of(2013, NOVEMBER, 23);
        final LocalDate endDate = LocalDate.of(2013, NOVEMBER, 23);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void testGetWorkDaysHalfDayZero() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);

        // Saturday
        final LocalDate date = LocalDate.of(2013, NOVEMBER, 23);

        final WorkingTime workingTime = createWorkingTime(person, date, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(date, date), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(MORNING, date, date, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void testGetWorkDaysForChristmasEve() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate date = LocalDate.of(2013, DECEMBER, 24);

        final WorkingTime workingTime = createWorkingTime(person, date, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(date, date), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, date, date, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(0.5));
    }

    @Test
    void testGetWorkDaysForChristmasEveDayLengthMorning() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate date = LocalDate.of(2013, DECEMBER, 24);

        final WorkingTime workingTime = createWorkingTime(person, date, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(date, date), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(MORNING, date, date, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(0.5));
    }

    @Test
    void testGetWorkDaysForNewYearsEve() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate date = LocalDate.of(2013, DECEMBER, 31);

        final WorkingTime workingTime = createWorkingTime(person, date, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(date, date), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, date, date, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(0.5));
    }

    @Test
    void testGetWorkDaysForNewYearsEveDayLengthMorning() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate date = LocalDate.of(2013, DECEMBER, 31);

        final WorkingTime workingTime = createWorkingTime(person, date, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(date, date), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(MORNING, date, date, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(0.5));
    }

    @Test
    void testGetWorkDaysForChristmasEveAndNewYearsHoliday() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2013, DECEMBER, 23);
        final LocalDate endDate = LocalDate.of(2014, JANUARY, 2);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(FULL, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(5));
    }

    @Test
    void testGetWorkDaysForChristmasEveAndNewYearsHolidayDayLengthMorning() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2013, DECEMBER, 23);
        final LocalDate endDate = LocalDate.of(2014, JANUARY, 2);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final BigDecimal workDaysCount = sut.getWorkDaysCount(MORNING, startDate, endDate, person);
        assertThat(workDaysCount).isEqualByComparingTo(BigDecimal.valueOf(2.5));
    }


    @Test
    void getWorkDaysCountForApplicationsBatchesWorkingTimeLoadingWithASingleQuery() {

        withDefaultCompanyClosures();

        final Person marlene = new Person("marlene", "Muster", "Marlene", "marlene@example.org");
        marlene.setId(1L);
        final Person peter = new Person("peter", "Muster", "Peter", "peter@example.org");
        peter.setId(2L);

        final LocalDate startDate = LocalDate.of(2013, DECEMBER, 16);
        final LocalDate endDate = LocalDate.of(2013, DECEMBER, 31);

        final Application marleneApplication = application(marlene, startDate, endDate, FULL);
        final Application peterApplication = application(peter, startDate, endDate, FULL);

        final WorkingTime marleneWorkingTime = createWorkingTime(marlene, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        final WorkingTime peterWorkingTime = createWorkingTime(peter, startDate, MONDAY, WEDNESDAY, FRIDAY, SATURDAY);
        when(workingTimeService.getByPersons(List.of(marlene, peter))).thenReturn(List.of(marleneWorkingTime, peterWorkingTime));

        final Map<Application, BigDecimal> workDaysCount = sut.getWorkDaysCountForApplications(List.of(marleneApplication, peterApplication));

        assertThat(workDaysCount.get(marleneApplication)).isEqualByComparingTo(BigDecimal.valueOf(9));
        assertThat(workDaysCount.get(peterApplication)).isEqualByComparingTo(BigDecimal.valueOf(8));

        // the whole point: working times are loaded once, not once per application
        verify(workingTimeService).getByPersons(List.of(marlene, peter));
        verify(workingTimeService, never()).getWorkingTimesByPersonAndDateRange(any(), any());
        // company closures are loaded once for all applications as well
        verify(companyClosureService, times(1)).getCompanyClosures(List.of(marlene.getIdAsPersonId(), peter.getIdAsPersonId()), startDate, endDate);
    }

    @Test
    void getWorkDaysCountForApplicationsLimitsPeriodToGivenDateRange() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);

        // application spans two years
        final Application application = application(person, LocalDate.of(2013, DECEMBER, 16), LocalDate.of(2014, JANUARY, 15), FULL);

        final WorkingTime workingTime = createWorkingTime(person, LocalDate.of(2013, DECEMBER, 16), MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getByPersons(List.of(person))).thenReturn(List.of(workingTime));

        // clip to 2013 -> only 16.12.2013 - 31.12.2013 is counted -> 9 work days
        final DateRange year2013 = new DateRange(LocalDate.of(2013, JANUARY, 1), LocalDate.of(2013, DECEMBER, 31));
        final Map<Application, BigDecimal> workDaysCount = sut.getWorkDaysCountForApplications(List.of(application), year2013);

        assertThat(workDaysCount.get(application)).isEqualByComparingTo(BigDecimal.valueOf(9));
    }

    @Test
    void getWorkDaysCountForApplicationsReturnsEmptyMapAndDoesNotQueryForNoApplications() {
        assertThat(sut.getWorkDaysCountForApplications(List.of())).isEmpty();
        verifyNoInteractions(workingTimeService);
    }

    @Test
    void getWorkDaysCountByYearForApplicationsBatchesWorkingTimeLoadingWithASingleQuery() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);

        // application spans two years
        final Application application = application(person, LocalDate.of(2013, DECEMBER, 23), LocalDate.of(2014, JANUARY, 2), FULL);

        final WorkingTime workingTime = createWorkingTime(person, LocalDate.of(2013, DECEMBER, 23), MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getByPersons(List.of(person))).thenReturn(List.of(workingTime));

        final Map<Application, SortedMap<Integer, BigDecimal>> workDaysByYear = sut.getWorkDaysCountByYearForApplications(List.of(application));

        assertThat(workDaysByYear.get(application)).containsExactly(entry(2013, BigDecimal.valueOf(4.0)), entry(2014, BigDecimal.valueOf(1.0)));

        // the whole point: working times are loaded once, not once per application
        verify(workingTimeService).getByPersons(List.of(person));
        verify(workingTimeService, never()).getWorkingTimesByPersonAndDateRange(any(), any());
    }

    @Test
    void getWorkDaysCountByYearForApplicationsReturnsEmptyMapAndDoesNotQueryForNoApplications() {
        assertThat(sut.getWorkDaysCountByYearForApplications(List.of())).isEmpty();
        verifyNoInteractions(workingTimeService);
    }

    private static Application application(Person person, LocalDate startDate, LocalDate endDate, DayLength dayLength) {
        final Application application = new Application();
        application.setPerson(person);
        application.setStartDate(startDate);
        application.setEndDate(endDate);
        application.setDayLength(dayLength);
        return application;
    }

    @Test
    void getWorkDaysCountByYearForPeriodWithinOneYear() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2010, DECEMBER, 17);
        final LocalDate endDate = LocalDate.of(2010, DECEMBER, 31);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final SortedMap<Integer, BigDecimal> workDaysByYear = sut.getWorkDaysCountByYear(FULL, startDate, endDate, person);
        assertThat(workDaysByYear).containsExactly(entry(2010, BigDecimal.valueOf(10.0)));
    }

    @Test
    void getWorkDaysCountByYearForPeriodSpanningTwoYears() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2013, DECEMBER, 23);
        final LocalDate endDate = LocalDate.of(2014, JANUARY, 2);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        // 2013: 23.12. (Mon) = 1, 24.12. = 0.5, 25./26.12. public holidays, 27.12. (Fri) = 1,
        //       28./29.12. weekend, 30.12. (Mon) = 1, 31.12. = 0.5 => 4
        // 2014: 01.01. public holiday, 02.01. (Thu) = 1 => 1
        final SortedMap<Integer, BigDecimal> workDaysByYear = sut.getWorkDaysCountByYear(FULL, startDate, endDate, person);
        assertThat(workDaysByYear).containsExactly(entry(2013, BigDecimal.valueOf(4.0)), entry(2014, BigDecimal.valueOf(1.0)));
    }

    @Test
    void getWorkDaysCountByYearForPeriodSpanningTwoYearsDayLengthMorning() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2013, DECEMBER, 23);
        final LocalDate endDate = LocalDate.of(2014, JANUARY, 2);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        final SortedMap<Integer, BigDecimal> workDaysByYear = sut.getWorkDaysCountByYear(MORNING, startDate, endDate, person);
        assertThat(workDaysByYear).containsExactly(entry(2013, BigDecimal.valueOf(2.0)), entry(2014, BigDecimal.valueOf(0.5)));
    }

    @Test
    void getWorkDaysCountByYearContainsYearWithoutWorkDays() {

        withDefaultCompanyClosures();

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        final LocalDate startDate = LocalDate.of(2021, DECEMBER, 25);
        final LocalDate endDate = LocalDate.of(2022, JANUARY, 1);

        final WorkingTime workingTime = createWorkingTime(person, startDate, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY);
        when(workingTimeService.getWorkingTimesByPersonAndDateRange(eq(person), any(DateRange.class))).thenReturn(Map.of(new DateRange(startDate, endDate), workingTime));

        // 2021: 25./26.12. weekend, 27.12.-30.12. (Mon-Thu) = 4, 31.12. = 0.5 => 4.5
        // 2022: 01.01. public holiday on saturday => 0
        final SortedMap<Integer, BigDecimal> workDaysByYear = sut.getWorkDaysCountByYear(FULL, startDate, endDate, person);
        assertThat(workDaysByYear).containsExactly(entry(2021, BigDecimal.valueOf(4.5)), entry(2022, BigDecimal.valueOf(0.0)));
    }

    private HolidayManager getHolidayManager() {
        return HolidayManager.getInstance(ManagerParameters.create(HolidayCalendar.GERMANY));
    }

    public static WorkingTime createWorkingTime(Person person, LocalDate validFrom, DayOfWeek... daysOfWeek) {
        final WorkingTime workingTime = new WorkingTime(person, validFrom, GERMANY_BADEN_WUERTTEMBERG, false);
        workingTime.setWorkingDays(List.of(daysOfWeek), FULL);
        return workingTime;
    }

    @Test
    void ensureGetWorkDaysCountThrowsForDateRangeLongerThanTheMaximumCalculatedDuration() {
        final Person person = new Person();
        final LocalDate startDate = LocalDate.of(2000, JANUARY, 1);
        final LocalDate endDate = LocalDate.of(2101, JANUARY, 1);

        assertThatThrownBy(() -> sut.getWorkDaysCount(FULL, startDate, endDate, person))
            .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(workingTimeService);
    }
}
