package org.synyx.urlaubsverwaltung.companyclosure.application;

import jakarta.persistence.EntityManager;
import org.jspecify.annotations.Nullable;
import org.springframework.context.MessageSource;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.account.Account;
import org.synyx.urlaubsverwaltung.account.AccountInteractionService;
import org.synyx.urlaubsverwaltung.account.AccountService;
import org.synyx.urlaubsverwaltung.account.HolidayAccountVacationDays;
import org.synyx.urlaubsverwaltung.account.VacationDaysService;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationInteractionService;
import org.synyx.urlaubsverwaltung.application.application.ApplicationOfCompanyClosureCancelledEvent;
import org.synyx.urlaubsverwaltung.application.application.ApplicationService;
import org.synyx.urlaubsverwaltung.application.application.ApplicationStatus;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyVacationPlanner.LinkedApplication;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyVacationPlanner.Plan;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyVacationPlanner.PlannedRun;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonActivePeriod;
import org.synyx.urlaubsverwaltung.person.PersonActivePeriodService;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNote;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteService;
import org.synyx.urlaubsverwaltung.user.UserSettingsService;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendarService;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.stream.Stream;

import static java.time.Month.DECEMBER;
import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.stream.Collectors.collectingAndThen;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.ALLOWED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.ALLOWED_CANCELLATION_REQUESTED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.CANCELLED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.TEMPORARY_ALLOWED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.WAITING;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;
import static org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteStatus.activeStatuses;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation.WorkingTimeCalendarEntryType.COMPANY_CLOSURE;
import static org.synyx.urlaubsverwaltung.workingtime.WorkingTimeCalendar.WorkingDayInformation.WorkingTimeCalendarEntryType.WORKDAY;

@Service
class CompanyClosureApplicationServiceImpl implements CompanyClosureApplicationService {

    private static final List<ApplicationStatus> ACTIVE_STATUSES = List.of(WAITING, TEMPORARY_ALLOWED, ALLOWED, ALLOWED_CANCELLATION_REQUESTED);

    private final CompanyClosureService companyClosureService;
    private final CompanyClosureExceptionRepository companyClosureExceptionRepository;
    private final PersonService personService;
    private final PersonActivePeriodService personActivePeriodService;
    private final ApplicationService applicationService;
    private final ApplicationInteractionService applicationInteractionService;
    private final SickNoteService sickNoteService;
    private final WorkingTimeCalendarService workingTimeCalendarService;
    private final AccountService accountService;
    private final VacationDaysService vacationDaysService;
    private final AccountInteractionService accountInteractionService;
    private final VacationTypeService vacationTypeService;
    private final UserSettingsService userSettingsService;
    private final MessageSource messageSource;
    private final EntityManager entityManager;
    private final Clock clock;

    @SuppressWarnings("java:S107") // the sync reads from all of them at once
    CompanyClosureApplicationServiceImpl(CompanyClosureService companyClosureService,
                                         CompanyClosureExceptionRepository companyClosureExceptionRepository,
                                         PersonService personService, PersonActivePeriodService personActivePeriodService,
                                         ApplicationService applicationService,
                                         ApplicationInteractionService applicationInteractionService,
                                         SickNoteService sickNoteService,
                                         WorkingTimeCalendarService workingTimeCalendarService,
                                         AccountService accountService, VacationDaysService vacationDaysService,
                                         AccountInteractionService accountInteractionService,
                                         VacationTypeService vacationTypeService,
                                         UserSettingsService userSettingsService, MessageSource messageSource,
                                         EntityManager entityManager, Clock clock) {
        this.companyClosureService = companyClosureService;
        this.companyClosureExceptionRepository = companyClosureExceptionRepository;
        this.personService = personService;
        this.personActivePeriodService = personActivePeriodService;
        this.applicationService = applicationService;
        this.applicationInteractionService = applicationInteractionService;
        this.sickNoteService = sickNoteService;
        this.workingTimeCalendarService = workingTimeCalendarService;
        this.accountService = accountService;
        this.vacationDaysService = vacationDaysService;
        this.accountInteractionService = accountInteractionService;
        this.vacationTypeService = vacationTypeService;
        this.userSettingsService = userSettingsService;
        this.messageSource = messageSource;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void syncEntry(Long closureId, Person modifier, LocalDate createFrom) {
        final LocalDate today = LocalDate.now(clock);
        final List<CompanyClosureEntry> entries = companyClosureService.lockAndReadCompanyClosures(List.of(closureId));
        // read after the lock: includes persons created while waiting for it
        final List<Person> persons = personService.getActivePersons();
        sync(entries, persons, SyncDates.from(today).withCreateFrom(createFrom), modifier, true);
    }

    @Override
    @Transactional
    public void syncAll() {
        final LocalDate today = LocalDate.now(clock);
        final List<CompanyClosureEntry> entries = lockTypedEntries();
        // read after the lock: includes persons created while waiting for it
        final List<Person> persons = personService.getActivePersons();
        syncAsLastModifier(entries, persons, SyncDates.from(today));
    }

    @Override
    @Transactional
    public void syncPerson(Person person, LocalDate createFrom, LocalDate cancelFrom, LocalDate changedUntil) {
        syncIfActive(person, new SyncDates(createFrom, cancelFrom, changedUntil));
    }

    private void syncIfActive(Person person, SyncDates dates) {
        if (person.isActive()) {
            syncAsLastModifier(lockTypedEntries(), List.of(person), dates);
        }
    }

    /**
     * The office cancelled an application of a closure: the person gets no applications for this occurrence anymore.
     */
    @EventListener
    @Transactional
    void on(ApplicationOfCompanyClosureCancelledEvent event) {
        final Application application = event.application();
        // a cancellation request makes no exception, only the cancellation itself
        if (application.getStatus() == CANCELLED) {
            final CompanyClosureEntry entry = getEntry(application.getCompanyClosureId());

            final CompanyClosureExceptionEntity exception = new CompanyClosureExceptionEntity();
            exception.setCompanyClosureId(entry.id());
            exception.setPersonId(application.getPerson().getId());
            exception.setOccurrenceYear(entry.occurrenceYear(application.getStartDate()));
            exception.setApplicationId(application.getId());
            companyClosureExceptionRepository.save(exception);

            final LocalDate today = LocalDate.now(clock);
            syncIfActive(application.getPerson(), SyncDates.from(today));
        }
    }

    private CompanyClosureEntry getEntry(Long closureId) {
        return companyClosureService.getCompanyClosureEntries().stream()
            .filter(entry -> entry.id().equals(closureId))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("No company closure with id " + closureId));
    }

    private List<CompanyClosureEntry> lockTypedEntries() {
        final List<Long> typedIds = companyClosureService.getCompanyClosureEntries().stream()
            .filter(CompanyClosureApplicationServiceImpl::hasType)
            .map(CompanyClosureEntry::id)
            .toList();
        return companyClosureService.lockAndReadCompanyClosures(typedIds);
    }

    private static boolean hasType(CompanyClosureEntry entry) {
        return entry.versions().stream().map(CompanyClosureVersion::vacationTypeId).anyMatch(Objects::nonNull);
    }

    /**
     * @param createFrom   first day to create missing applications for
     * @param cancelFrom   first day to cancel applications that no longer match
     * @param changedUntil with {@code cancelFrom} the days whose occurrences before the current year are planned, see
     *                     {@link #syncPerson}
     */
    private record SyncDates(LocalDate createFrom, LocalDate cancelFrom, LocalDate changedUntil) {

        static SyncDates from(LocalDate today) {
            return new SyncDates(today, today, today);
        }

        SyncDates withCreateFrom(LocalDate createFrom) {
            return new SyncDates(createFrom, cancelFrom, changedUntil);
        }
    }

    /**
     * Syncs in the transaction of the caller, whose entities stay attached. The last modifier of a closure version
     * changes its applications.
     */
    private void syncAsLastModifier(List<CompanyClosureEntry> entries, List<Person> persons, SyncDates dates) {
        sync(entries, persons, dates, null, false);
    }

    /**
     * Syncs the occurrences of the current and the next year.
     *
     * @param entries                   locked, see {@link CompanyClosureService#lockAndReadCompanyClosures}
     * @param modifier                  applier and canceller of the changed applications, {@code null} for the last
     *                                  modifier of the version valid on the first day of the application or the person
     *                                  if there is none
     * @param clearsPersistenceContext  whether the sync runs in a transaction of its own: then it clears the persistence
     *                                  context before each plan, which detaches the entities of a caller sharing it
     */
    private void sync(List<CompanyClosureEntry> entries, List<Person> persons, SyncDates dates,
                      @Nullable Person modifier, boolean clearsPersistenceContext) {
        final Plans plans = plans(entries, persons, dates);
        final Map<Person, Locale> localeByPerson = plans.plans().isEmpty() ? Map.of() : userSettingsService.getEffectiveLocale(persons);
        // the remaining vacation days of the following years are updated once for all persons at the end
        final Map<Person, Integer> firstChangedYearByPerson = new LinkedHashMap<>();
        // the last modifier of a version is the same for every person, it is looked up once per sync
        final Map<ClosureVersion, Optional<Person>> modifierByVersion = new HashMap<>();

        for (PersonPlan personPlan : plans.plans()) {
            if (clearsPersistenceContext) {
                // every query checks all entities of the context for changes, and the context grows by every plan: a
                // save for 1000 persons took two minutes, cleared before each plan twelve seconds, every 100 plans 29
                entityManager.flush();
                entityManager.clear();
            }
            final CompanyClosureEntry entry = personPlan.entry();
            final Person person = personPlan.person();
            final Plan plan = personPlan.plan();
            final Function<LocalDate, Optional<Person>> modifierOn = modifierOn(entry, modifier, modifierByVersion);
            final Locale locale = localeByPerson.getOrDefault(person, Locale.GERMAN);
            for (Application application : personPlan.linked()) {
                if (plan.toCancel().contains(application.getId())) {
                    final Person canceller = modifierOn.apply(application.getStartDate()).orElse(person);
                    final String comment = messageSource.getMessage("company-closure.application.comment.changed", null, locale);
                    applicationInteractionService.cancelForCompanyClosure(application, canceller, comment);
                    firstChangedYearByPerson.merge(person, application.getStartDate().getYear(), Math::min);
                }
            }
            for (PlannedRun run : plan.toCreate()) {
                final Application application = newApplication(entry, person, run, plans.vacationTypeById().get(run.vacationTypeId()));
                final Person applier = modifierOn.apply(run.start()).orElse(person);
                final String comment = messageSource.getMessage("company-closure.application.comment.created", new Object[]{entry.name(locale)}, locale);
                applicationInteractionService.allowForCompanyClosure(application, applier, comment);
                firstChangedYearByPerson.merge(person, run.start().getYear(), Math::min);
            }
        }

        firstChangedYearByPerson.entrySet().stream()
            .collect(groupingBy(Map.Entry::getValue, TreeMap::new, mapping(Map.Entry::getKey, toList())))
            .forEach(accountInteractionService::updateRemainingVacationDays);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Impact> impact(CompanyClosureEntry resultingEntry, LocalDate createFrom) {
        if (!hasType(resultingEntry)) {
            return List.of();
        }
        final LocalDate today = LocalDate.now(clock);
        final Plans plans = plans(List.of(resultingEntry), personService.getActivePersons(), SyncDates.from(today).withCreateFrom(createFrom));
        final Map<Person, Demand> demandByPerson = demandByPerson(plans);

        final Map<Integer, Map<Person, HolidayAccountVacationDays>> leftByYear = new HashMap<>();
        final List<Impact> impacts = new ArrayList<>();
        for (Map.Entry<Person, Demand> personDemand : demandByPerson.entrySet()) {
            final Person person = personDemand.getKey();
            for (int year : personDemand.getValue().needed.keySet()) {
                final HolidayAccountVacationDays left = leftByYear.computeIfAbsent(year, y -> daysLeftByPerson(plans.accounts(), y)).get(person);
                final HolidayAccountVacationDays leftPreviousYear = leftByYear.computeIfAbsent(year - 1, y -> daysLeftByPerson(plans.accounts(), y)).get(person);
                impacts.add(impactOf(person, year, personDemand.getValue(), left, leftPreviousYear));
            }
        }
        impacts.sort(comparing((Impact impact) -> impact.person().getNiceName()).thenComparing(Impact::year));
        return impacts;
    }

    private Map<Person, HolidayAccountVacationDays> daysLeftByPerson(List<Account> accounts, int year) {
        final List<Account> accountsOfYear = accounts.stream().filter(account -> account.getYear() == year).toList();
        if (accountsOfYear.isEmpty()) {
            return Map.of();
        }
        final List<Account> accountsNextYear = accounts.stream().filter(account -> account.getYear() == year + 1).toList();
        return vacationDaysService.getVacationDaysLeft(accountsOfYear, Year.of(year), accountsNextYear).values().stream()
            .collect(toMap(left -> left.account().getPerson(), Function.identity()));
    }

    private static Impact impactOf(Person person, int year, Demand demand, @Nullable HolidayAccountVacationDays left,
                                   @Nullable HolidayAccountVacationDays leftPreviousYear) {
        final BigDecimal needed = demand.needed.get(year);
        final BigDecimal credit = demand.credit.getOrDefault(year, BigDecimal.ZERO);
        final LocalDate firstDay = demand.firstDay.get(year);
        if (left != null) {
            // remaining days that expire before the first day are not counted
            final Account account = left.account();
            final BigDecimal available = left.vacationDaysYear().getLeftVacationDays(firstDay, account.doRemainingVacationDaysExpire(), account.getExpiryDate());
            return new Impact(person, year, available.add(credit), needed, false);
        }
        if (leftPreviousYear != null) {
            return new Impact(person, year, projectedDaysLeft(leftPreviousYear, demand, year, firstDay).add(credit), needed, true);
        }
        return new Impact(person, year, credit, needed, false);
    }

    /**
     * The days of the account the next application of the year creates from the previous year's, as
     * {@link org.synyx.urlaubsverwaltung.account.AccountInteractionService#autoCreateOrUpdateNextYearsHolidaysAccount}
     * does: the annual days of the previous year and the days left at its end, after the save. Days the previous year
     * overdraws are carried over as well.
     */
    private static BigDecimal projectedDaysLeft(HolidayAccountVacationDays leftPreviousYear, Demand demand, int year, LocalDate firstDay) {
        final Account previous = leftPreviousYear.account();
        final LocalDate lastDayOfPreviousYear = Year.of(year - 1).atMonth(DECEMBER).atEndOfMonth();
        final BigDecimal carriedOver = leftPreviousYear.vacationDaysYear()
            .getLeftVacationDays(lastDayOfPreviousYear, previous.doRemainingVacationDaysExpire(), previous.getExpiryDate())
            .add(demand.credit.getOrDefault(year - 1, BigDecimal.ZERO))
            .subtract(demand.needed.getOrDefault(year - 1, BigDecimal.ZERO));
        // the carried over days expire like those of the previous year, a year later. overdrawn days never expire, the
        // account takes them from the annual days.
        final boolean expired = previous.doRemainingVacationDaysExpire() && !firstDay.isBefore(previous.getExpiryDate().withYear(year));
        return previous.getAnnualVacationDays().add(expired ? carriedOver.min(BigDecimal.ZERO) : carriedOver);
    }

    @Override
    @Transactional(readOnly = true)
    public List<YearSummary> summaries(Long closureId) {
        final CompanyClosureEntry entry = getEntry(closureId);
        final int currentYear = Year.now(clock).getValue();

        final Map<Integer, Long> personsByYear = applicationService.getForCompanyClosure(closureId, ACTIVE_STATUSES, Year.of(currentYear).atDay(1)).stream()
            .filter(application -> entry.occurrenceYear(application.getStartDate()) >= currentYear)
            .collect(groupingBy(application -> entry.occurrenceYear(application.getStartDate()),
                collectingAndThen(mapping(Application::getPerson, toSet()), persons -> (long) persons.size())));
        final List<CompanyClosureExceptionEntity> exceptions = companyClosureExceptionRepository.findByCompanyClosureIdAndOccurrenceYearGreaterThanEqual(closureId, currentYear);
        final Map<Long, String> nameByPersonId = exceptions.isEmpty() ? Map.of()
            : personService.getAllPersonsByIds(exceptions.stream().map(exception -> new PersonId(exception.getPersonId())).toList()).stream()
                .collect(toMap(Person::getId, Person::getNiceName));

        return Stream.of(currentYear, currentYear + 1)
            .map(year -> new YearSummary(year, personsByYear.getOrDefault(year, 0L).intValue(), exceptions.stream()
                .filter(exception -> exception.getOccurrenceYear() == year)
                .map(exception -> new ExceptionLink(nameByPersonId.getOrDefault(exception.getPersonId(), ""), exception.getApplicationId()))
                .sorted(comparing(ExceptionLink::personName))
                .toList()))
            .filter(summary -> summary.personsWithApplications() > 0 || !summary.exceptions().isEmpty())
            .toList();
    }

    private static Map<Person, Demand> demandByPerson(Plans plans) {
        final Map<Person, Demand> demandByPerson = new HashMap<>();
        for (PersonPlan personPlan : plans.plans()) {
            final Demand demand = new Demand();
            for (PlannedRun run : personPlan.plan().toCreate()) {
                addWorkDays(demand.needed, demand.firstDay, run.start(), run.end(), run.dayLength(), personPlan.workDayLength());
            }
            // the applications the save cancels are deducted from the days left already
            for (Application application : personPlan.linked()) {
                if (personPlan.plan().toCancel().contains(application.getId())) {
                    addWorkDays(demand.credit, new HashMap<>(), application.getStartDate(), application.getEndDate(), application.getDayLength(), personPlan.workDayLength());
                }
            }
            demandByPerson.merge(personPlan.person(), demand, (a, b) -> a);
        }
        return demandByPerson;
    }

    private static final class Demand {
        private final Map<Integer, BigDecimal> needed = new HashMap<>();
        private final Map<Integer, LocalDate> firstDay = new HashMap<>();
        private final Map<Integer, BigDecimal> credit = new HashMap<>();
    }

    /**
     * Adds the work days of the days to the sum of their year, and remembers the first day of each year.
     */
    private static void addWorkDays(Map<Integer, BigDecimal> sumByYear, Map<Integer, LocalDate> firstDayByYear, LocalDate start, LocalDate end,
                                    DayLength dayLength, Function<LocalDate, DayLength> workDayLength) {
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            final BigDecimal days = dayLength.isHalfDay() ? dayLength.getDuration() : workDayLength.apply(date).getDuration();
            if (days.signum() > 0) {
                sumByYear.merge(date.getYear(), days, BigDecimal::add);
                firstDayByYear.putIfAbsent(date.getYear(), date);
            }
        }
    }

    private record PersonPlan(CompanyClosureEntry entry, Person person, List<Application> linked, Plan plan,
                              Function<LocalDate, DayLength> workDayLength) {
    }

    private record Plans(List<PersonPlan> plans, Map<Long, VacationType<?>> vacationTypeById, List<Account> accounts) {
    }

    /**
     * Plans the applications of the occurrences of the current and the next year without executing them, also of the
     * occurrences before the current year that close a day from {@code cancelFrom} to {@code changedUntil}. All data
     * is loaded once for all persons.
     */
    private Plans plans(List<CompanyClosureEntry> entries, List<Person> persons, SyncDates dates) {
        if (entries.isEmpty() || persons.isEmpty()) {
            return new Plans(List.of(), Map.of(), List.of());
        }

        final int currentYear = Year.now(clock).getValue();
        final LocalDate startOfYear = Year.of(currentYear).atDay(1);
        // a sick note also changes the applications of the past occurrences it falls into, e.g. the new year part of
        // the last one. They are only shrunk: no day before createFrom is created outside a linked application.
        final Map<Long, Set<Integer>> pastOccurrenceYearsByClosureId = entries.stream()
            .collect(toMap(CompanyClosureEntry::id, entry -> closedOccurrenceYears(entry, dates.cancelFrom(), dates.changedUntil(), currentYear)));
        // planned from their first day, so an unchanged application of a past occurrence matches its wanted run
        final LocalDate from = entries.stream()
            .flatMap(entry -> pastOccurrenceYearsByClosureId.get(entry.id()).stream().map(year -> firstDayOfOccurrence(entry, year)))
            .reduce(startOfYear, BinaryOperator.minBy(naturalOrder()));
        final Map<Long, LocalDate> lastDayByClosureId = entries.stream()
            .collect(toMap(CompanyClosureEntry::id, entry -> lastDayOfOccurrence(entry, currentYear + 1)));
        final LocalDate to = lastDayByClosureId.values().stream().max(naturalOrder()).orElseThrow();

        final Map<Person, List<Application>> applicationsByPerson = applicationService.getForStatesAndPerson(ACTIVE_STATUSES, persons, from, to).stream()
            .collect(groupingBy(Application::getPerson));
        final Map<Person, List<SickNote>> sickNotesByPerson = sickNoteService.getForStatesAndPerson(activeStatuses(), persons, from, to).stream()
            .collect(groupingBy(SickNote::getPerson));
        final Map<Person, WorkingTimeCalendar> calendarByPerson = workingTimeCalendarService.getWorkingTimesByPersons(persons, new DateRange(from, to));
        final List<Account> accounts = new ArrayList<>();
        for (int year = from.getYear(); year <= to.getYear(); year++) {
            accounts.addAll(accountService.getHolidaysAccount(year, persons));
        }
        final Map<Person, List<Account>> accountsByPerson = accounts.stream().collect(groupingBy(Account::getPerson));
        final Map<Long, List<CompanyClosureExceptionEntity>> exceptionsByPersonId = companyClosureExceptionRepository.findByOccurrenceYearGreaterThanEqual(from.getYear()).stream()
            .collect(groupingBy(CompanyClosureExceptionEntity::getPersonId));
        final Map<Long, VacationType<?>> vacationTypeById = vacationTypeService.getAllVacationTypes().stream()
            .collect(toMap(VacationType::getId, Function.identity()));
        final List<PersonId> personIds = persons.stream().map(Person::getIdAsPersonId).toList();
        final ZoneId zone = clock.getZone();
        final Instant fromInstant = from.atStartOfDay(zone).toInstant();
        final Instant toInstant = to.plusDays(1).atStartOfDay(zone).toInstant();
        final Map<PersonId, List<PersonActivePeriod>> activePeriodsByPersonId = personActivePeriodService.getActivePeriodsOverlapping(personIds, fromInstant, toInstant);

        final List<PersonPlan> personPlans = new ArrayList<>();
        for (CompanyClosureEntry entry : entries) {
            // the other occurrences of past years stay as they are, even if they would be planned differently today
            final Set<Integer> pastOccurrenceYears = pastOccurrenceYearsByClosureId.get(entry.id());
            final IntPredicate isPlanned = year -> year >= currentYear || pastOccurrenceYears.contains(year);
            for (Person person : persons) {
                final WorkingTimeCalendar calendar = calendarByPerson.get(person);
                final Function<LocalDate, DayLength> workDayLength = date -> workDayLength(calendar, entry, date);
                final List<Application> applications = applicationsByPerson.getOrDefault(person, List.of());
                final List<Application> linked = applications.stream()
                    .filter(application -> isLinked(entry, application) && isPlanned.test(entry.occurrenceYear(application.getStartDate())))
                    .toList();
                final Map<LocalDate, DayLength> ownDays = ownDays(entry, applications, sickNotesByPerson.getOrDefault(person, List.of()));
                final List<PersonActivePeriod> activePeriods = activePeriodsByPersonId.getOrDefault(person.getIdAsPersonId(), List.of());
                final Coverage coverage = new Coverage(accountsByPerson.getOrDefault(person, List.of()), activePeriods, zone, dates.createFrom(), linked, ownDays);
                final Set<Integer> exceptedYears = exceptionsByPersonId.getOrDefault(person.getId(), List.of()).stream()
                    .filter(exception -> exception.getCompanyClosureId().equals(entry.id()))
                    .map(CompanyClosureExceptionEntity::getOccurrenceYear)
                    .collect(toSet());

                final List<PlannedRun> wanted = CompanyVacationPlanner.wantedRuns(entry, from, lastDayByClosureId.get(entry.id()), workDayLength, coverage::on, exceptedYears).stream()
                    .filter(run -> isPlanned.test(entry.occurrenceYear(run.start())))
                    .filter(run -> vacationTypeById.get(run.vacationTypeId()).isOfCategory(HOLIDAY))
                    .toList();
                final List<LinkedApplication> existing = linked.stream().map(CompanyClosureApplicationServiceImpl::toLinked).toList();
                personPlans.add(new PersonPlan(entry, person, linked, CompanyVacationPlanner.plan(wanted, existing, dates.cancelFrom(), workDayLength), workDayLength));
            }
        }
        return new Plans(personPlans, vacationTypeById, accounts);
    }

    /**
     * @param modifierByVersion the last modifiers looked up so far, filled by the returned function
     * @return the modifier if given, otherwise the last modifier of the version valid at a date, looked up once per version
     */
    private Function<LocalDate, Optional<Person>> modifierOn(CompanyClosureEntry entry, @Nullable Person modifier,
                                                             Map<ClosureVersion, Optional<Person>> modifierByVersion) {
        if (modifier != null) {
            return date -> Optional.of(modifier);
        }
        return date -> modifierByVersion.computeIfAbsent(new ClosureVersion(entry.id(), entry.versionAt(date)), version -> lastModifierOfVersionAt(entry, date));
    }

    /**
     * Identifies the version of a closure valid at a date, closures may have equal versions.
     */
    private record ClosureVersion(Long closureId, Optional<CompanyClosureVersion> version) {
    }

    private Optional<Person> lastModifierOfVersionAt(CompanyClosureEntry entry, LocalDate date) {
        return companyClosureService.lastModifierOfVersionAt(entry.id(), date)
            .flatMap(personId -> personService.getPersonByID(personId.value()));
    }

    /**
     * @return the last day of the occurrence starting in the given year, after 31.12. for a period over the new year
     */
    private static LocalDate lastDayOfOccurrence(CompanyClosureEntry entry, int year) {
        LocalDate date = LocalDate.of(year, DECEMBER, 31);
        while (entry.occurrenceYear(date.plusDays(1)) == year) {
            date = date.plusDays(1);
        }
        return date;
    }

    /**
     * @return the working time on the date. A day the entry gives as vacation is no closed day: the calendar is computed
     * from the stored closures, it still closes the day while a save that gives it a type is planned.
     */
    private static DayLength workDayLength(@Nullable WorkingTimeCalendar calendar, CompanyClosureEntry entry, LocalDate date) {
        final WorkingDayInformation day = calendar == null ? null : calendar.workingDays().get(date);
        if (day == null) {
            return ZERO;
        }
        if (entry.vacationTypeIdOn(date).isEmpty()) {
            return day.dayLength();
        }
        final boolean morning = day.morning() == WORKDAY || day.morning() == COMPANY_CLOSURE;
        final boolean noon = day.noon() == WORKDAY || day.noon() == COMPANY_CLOSURE;
        if (morning && noon) {
            return FULL;
        }
        if (morning) {
            return MORNING;
        }
        return noon ? NOON : ZERO;
    }

    /**
     * @return whether the application belongs to the closure, never for a closure that is not saved yet
     */
    private static boolean isLinked(CompanyClosureEntry entry, Application application) {
        return entry.id() != null && entry.id().equals(application.getCompanyClosureId());
    }

    /**
     * @return the years before {@code currentYear} of the occurrences that close a day from {@code from} to {@code to}
     */
    private static Set<Integer> closedOccurrenceYears(CompanyClosureEntry entry, LocalDate from, LocalDate to, int currentYear) {
        return from.datesUntil(to.plusDays(1))
            .filter(date -> entry.dayLengthOn(date) != ZERO)
            .map(entry::occurrenceYear)
            .filter(year -> year < currentYear)
            .collect(toSet());
    }

    /**
     * @return the first closed day of the occurrence starting in the given year, which closes at least one day
     */
    private static LocalDate firstDayOfOccurrence(CompanyClosureEntry entry, int year) {
        LocalDate date = lastDayOfOccurrence(entry, year - 1).plusDays(1);
        while (entry.dayLengthOn(date) == ZERO) {
            date = date.plusDays(1);
        }
        return date;
    }

    /**
     * @return the portion of each day the person covers with their own applications, applications of other closures
     * included, and sick notes
     */
    private static Map<LocalDate, DayLength> ownDays(CompanyClosureEntry entry, List<Application> applications, List<SickNote> sickNotes) {
        final Map<LocalDate, DayLength> ownDays = new HashMap<>();
        for (Application application : applications) {
            if (!isLinked(entry, application)) {
                application.getStartDate().datesUntil(application.getEndDate().plusDays(1))
                    .forEach(date -> ownDays.merge(date, application.getDayLength(), CompanyClosureApplicationServiceImpl::union));
            }
        }
        for (SickNote sickNote : sickNotes) {
            sickNote.getStartDate().datesUntil(sickNote.getEndDate().plusDays(1))
                .forEach(date -> ownDays.merge(date, sickNote.getDayLength(), CompanyClosureApplicationServiceImpl::union));
        }
        return ownDays;
    }

    private static DayLength union(DayLength a, DayLength b) {
        if (a == ZERO || a == b) {
            return b;
        }
        return b == ZERO ? a : FULL;
    }

    private static LinkedApplication toLinked(Application application) {
        return new LinkedApplication(application.getId(), application.getStartDate(), application.getEndDate(),
            application.getDayLength(), application.getVacationType().getId());
    }

    private static Application newApplication(CompanyClosureEntry entry, Person person, PlannedRun run, VacationType<?> vacationType) {
        final Application application = new Application();
        application.setPerson(person);
        application.setStartDate(run.start());
        application.setEndDate(run.end());
        application.setDayLength(run.dayLength());
        application.setVacationType(vacationType);
        application.setCompanyClosureId(entry.id());
        return application;
    }

    /**
     * The days a closure gives no application for, besides non-work days and exceptions.
     *
     * @param accounts      holiday accounts of the person, a day outside the account of its year is covered. A year
     *                      without an account does not limit its days.
     * @param activePeriods periods the person was active in, a day outside all of them is covered
     * @param zone          to tell the day of the start and end of an active period
     * @param createFrom days before are covered unless a linked application contains them, so they are kept but no
     *                   missing ones are created
     * @param linked     the applications of the closure, they never cover a day
     * @param ownDays    portion covered by the person's own applications and sick notes
     */
    private record Coverage(List<Account> accounts, List<PersonActivePeriod> activePeriods, ZoneId zone, LocalDate createFrom,
                            List<Application> linked, Map<LocalDate, DayLength> ownDays) {

        DayLength on(LocalDate date) {
            final boolean outsideAccount = accounts.stream().anyMatch(account -> isOutside(account, date));
            final boolean inactive = activePeriods.stream().noneMatch(period -> isActive(period, date));
            final boolean notCreated = date.isBefore(createFrom) && linked.stream().noneMatch(application -> contains(application, date));
            return outsideAccount || inactive || notCreated ? FULL : ownDays.getOrDefault(date, ZERO);
        }

        /**
         * @return whether the person was active on the date, the day the period ends on is no longer active
         */
        private boolean isActive(PersonActivePeriod period, LocalDate date) {
            final boolean started = !date.isBefore(LocalDate.ofInstant(period.validFrom(), zone));
            return started && period.validTo().map(validTo -> date.isBefore(LocalDate.ofInstant(validTo, zone))).orElse(true);
        }

        private static boolean isOutside(Account account, LocalDate date) {
            return account.getYear() == date.getYear() && (date.isBefore(account.getValidFrom()) || date.isAfter(account.getValidTo()));
        }

        private static boolean contains(Application application, LocalDate date) {
            return !date.isBefore(application.getStartDate()) && !date.isAfter(application.getEndDate());
        }
    }
}
