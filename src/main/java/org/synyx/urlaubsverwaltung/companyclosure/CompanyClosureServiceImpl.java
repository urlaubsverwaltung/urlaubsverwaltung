package org.synyx.urlaubsverwaltung.companyclosure;

import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.period.DateLimits;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonDeletedEvent;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.settings.InitialDefaultSettingsSavedEvent;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import static java.time.Month.DECEMBER;
import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.Comparator.nullsFirst;
import static java.util.Locale.forLanguageTag;
import static java.util.Optional.ofNullable;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toMap;
import static org.springframework.util.StringUtils.hasText;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;

@Service
class CompanyClosureServiceImpl implements CompanyClosureService {

    private static final String NAME_FALLBACK_MESSAGE_KEY = "absences.overview.company-closure";

    private static final Comparator<CompanyClosureVersionEntity> BY_VALID_FROM =
        comparing(CompanyClosureVersionEntity::getValidFrom, nullsFirst(naturalOrder()));

    private final CompanyClosureRepository companyClosureRepository;
    private final CompanyClosureVersionRepository companyClosureVersionRepository;
    private final CompanyClosureExcludedPersonRepository companyClosureExcludedPersonRepository;
    private final Clock clock;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final MessageSource messageSource;
    private final VacationTypeService vacationTypeService;

    CompanyClosureServiceImpl(CompanyClosureRepository companyClosureRepository,
                              CompanyClosureVersionRepository companyClosureVersionRepository,
                              CompanyClosureExcludedPersonRepository companyClosureExcludedPersonRepository,
                              Clock clock, ApplicationEventPublisher applicationEventPublisher,
                              MessageSource messageSource, VacationTypeService vacationTypeService) {
        this.companyClosureRepository = companyClosureRepository;
        this.companyClosureVersionRepository = companyClosureVersionRepository;
        this.companyClosureExcludedPersonRepository = companyClosureExcludedPersonRepository;
        this.clock = clock;
        this.applicationEventPublisher = applicationEventPublisher;
        this.messageSource = messageSource;
        this.vacationTypeService = vacationTypeService;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompanyClosure> getCompanyClosures(LocalDate from, LocalDate to) {
        final List<ClosedDay> closedDays = closedDays(from, to);
        final Map<Long, Function<Locale, String>> nameByLocaleByClosureId = nameByLocaleByClosureId(closedDays);
        return closedDays.stream()
            .map(closedDay -> closedDay.toCompanyClosure(nameByLocaleByClosureId))
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<PersonId, List<CompanyClosure>> getCompanyClosures(Collection<PersonId> personIds, LocalDate from, LocalDate to) {
        final List<ClosedDay> closedDays = closedDays(from, to);
        final Map<Long, Function<Locale, String>> nameByLocaleByClosureId = nameByLocaleByClosureId(closedDays);
        final Map<PersonId, List<CompanyClosure>> closuresByPerson = new LinkedHashMap<>();
        for (PersonId personId : personIds) {
            final List<CompanyClosure> closures = closedDays.stream()
                .filter(closedDay -> closedDay.appliesTo(personId))
                .map(closedDay -> closedDay.toCompanyClosure(nameByLocaleByClosureId))
                .toList();
            closuresByPerson.put(personId, closures);
        }
        return closuresByPerson;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompanyClosure> getCompanyClosures(PersonId personId, LocalDate from, LocalDate to) {
        return getCompanyClosures(List.of(personId), from, to).get(personId);
    }

    /**
     * @return one entry per date and closure that closes it, sorted by date
     */
    private List<ClosedDay> closedDays(LocalDate from, LocalDate to) {
        final DateRange dateRange = new DateRange(from, to);
        DateLimits.requireCalculableDuration(dateRange);

        final List<CompanyClosureEntry> entries = entriesWithoutNames();
        final List<ClosedDay> closedDays = new ArrayList<>();
        for (LocalDate date : dateRange) {
            for (CompanyClosureEntry entry : entries) {
                final DayLength dayLength = entry.closedDayLengthOn(date);
                if (!dayLength.isZero()) {
                    closedDays.add(new ClosedDay(entry, date, dayLength));
                }
            }
        }
        return closedDays;
    }

    /**
     * Only closures within the range need their names, most ranges contain none.
     */
    private Map<Long, Function<Locale, String>> nameByLocaleByClosureId(List<ClosedDay> closedDays) {
        if (closedDays.isEmpty()) {
            return Map.of();
        }
        return companyClosureRepository.findAll().stream()
            .collect(toMap(CompanyClosureEntity::getId, this::nameByLocale));
    }

    private record ClosedDay(CompanyClosureEntry entry, LocalDate date, DayLength dayLength) {
        CompanyClosure toCompanyClosure(Map<Long, Function<Locale, String>> nameByLocaleByClosureId) {
            return new CompanyClosure(date, dayLength, nameByLocaleByClosureId.get(entry.id()));
        }

        boolean appliesTo(PersonId personId) {
            return !entry.isExcluded(personId, date);
        }
    }

    /**
     * @return the closures with their versions and exclusions only, for computations that need no names
     */
    private List<CompanyClosureEntry> entriesWithoutNames() {
        final Map<Long, List<CompanyClosureExclusion>> exclusionsByClosureId = exclusionsByClosureId();
        return versionsByClosureId().entrySet().stream()
            .map(versions -> entryWithoutName(versions.getKey(), versions.getValue(), exclusionsByClosureId))
            .toList();
    }

    private static CompanyClosureEntry entryWithoutName(Long id, List<CompanyClosureVersion> versions,
                                                        Map<Long, List<CompanyClosureExclusion>> exclusionsByClosureId) {
        final List<CompanyClosureExclusion> exclusions = exclusionsByClosureId.getOrDefault(id, List.of());
        return new CompanyClosureEntry(id, locale -> "", Map.of(), versions, null, exclusions);
    }

    /**
     * @return the exclusions of each closure
     */
    private Map<Long, List<CompanyClosureExclusion>> exclusionsByClosureId() {
        return companyClosureExcludedPersonRepository.findAll().stream()
            .sorted(comparing(CompanyClosureExcludedPersonEntity::getId))
            .collect(groupingBy(CompanyClosureExcludedPersonEntity::getCompanyClosureId, mapping(CompanyClosureServiceImpl::toExclusion, toList())));
    }

    private static CompanyClosureExclusion toExclusion(CompanyClosureExcludedPersonEntity entity) {
        return new CompanyClosureExclusion(new PersonId(entity.getPersonId()), entity.getExcludedFrom(), entity.getExcludedUntil());
    }

    /**
     * Saves the selection of the excluded persons from the given date on, see {@link CompanyClosureExclusion#withSelection}.
     *
     * @return whether the exclusions changed
     */
    private boolean selectExcludedPersons(Long id, Set<PersonId> selectedPersonIds, LocalDate from) {
        final List<CompanyClosureExcludedPersonEntity> stored = companyClosureExcludedPersonRepository.findByCompanyClosureId(id).stream()
            .sorted(comparing(CompanyClosureExcludedPersonEntity::getId))
            .toList();
        final List<CompanyClosureExclusion> exclusions = stored.stream()
            .map(CompanyClosureServiceImpl::toExclusion)
            .toList();
        final List<CompanyClosureExclusion> changed = CompanyClosureExclusion.withSelection(exclusions, selectedPersonIds, from);
        if (changed.equals(exclusions)) {
            return false;
        }
        companyClosureExcludedPersonRepository.deleteAll(stored);
        final List<CompanyClosureExcludedPersonEntity> entities = changed.stream()
            .map(exclusion -> toEntity(id, exclusion))
            .toList();
        companyClosureExcludedPersonRepository.saveAll(entities);
        return true;
    }

    private static CompanyClosureExcludedPersonEntity toEntity(Long closureId, CompanyClosureExclusion exclusion) {
        final CompanyClosureExcludedPersonEntity entity = new CompanyClosureExcludedPersonEntity();
        entity.setCompanyClosureId(closureId);
        entity.setPersonId(exclusion.personId().value());
        entity.setExcludedFrom(exclusion.from());
        entity.setExcludedUntil(exclusion.until());
        return entity;
    }

    /**
     * @return whether the version was saved, {@code false} if the version valid at validFrom has the same values
     */
    private boolean addVersion(Long id, CompanyClosurePeriod period, DayLength dayLength, LocalDate validFrom, @Nullable Long vacationTypeId, Person modifier) {
        requireNotBeforeCurrentYear(validFrom);
        requireValid(period, dayLength);
        getEntity(id);

        // the version starting at validFrom, otherwise the one the new version would follow
        final Optional<CompanyClosureVersionEntity> validAt = versionValidAt(companyClosureVersionRepository.findAll(), id, validFrom);
        if (validAt.isPresent() && isSame(validAt.get(), period, dayLength, vacationTypeId)) {
            return false;
        }
        final CompanyClosureVersionEntity version = validAt
            .filter(sameValidFrom -> validFrom.equals(sameValidFrom.getValidFrom()))
            .orElseGet(CompanyClosureVersionEntity::new);
        requireTypeKept(version, vacationTypeId);
        version.setCompanyClosureId(id);
        version.setValidFrom(validFrom);
        version.setPeriod(period);
        version.setDayLength(dayLength);
        version.setVacationTypeId(vacationTypeId);
        version.setLastModifiedAt(Instant.now(clock));
        version.setLastModifiedBy(modifier);
        companyClosureVersionRepository.save(version);
        return true;
    }

    /**
     * Applications are given for the days of a started version, they would stay without its type or with one the sync
     * gives no applications for.
     */
    private void requireTypeKept(CompanyClosureVersionEntity version, @Nullable Long newVacationTypeId) {
        final Long storedTypeId = version.getVacationTypeId();
        final boolean started = version.getValidFrom() != null && !version.getValidFrom().isAfter(LocalDate.now(clock));
        if (started && storedTypeId != null && !storedTypeId.equals(newVacationTypeId) && !isHolidayType(newVacationTypeId)) {
            throw new IllegalArgumentException("The company closure version starting at " + version.getValidFrom() + " has started, its absence type must be kept or replaced by one of the category holiday.");
        }
    }

    private boolean isHolidayType(@Nullable Long vacationTypeId) {
        return vacationTypeId != null && vacationTypeService.getById(vacationTypeId).filter(type -> type.isOfCategory(HOLIDAY)).isPresent();
    }

    private static boolean isSame(CompanyClosureVersionEntity version, CompanyClosurePeriod period, DayLength dayLength, @Nullable Long vacationTypeId) {
        return dayLength.equals(version.getDayLength()) && period.equals(version.getPeriod()) && Objects.equals(vacationTypeId, version.getVacationTypeId());
    }

    /**
     * @return whether versions were changed
     */
    private boolean changeVersions(Long id, Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom, Person modifier) {
        if (changesByOldValidFrom.isEmpty()) {
            return false;
        }
        getEntity(id);
        final List<CompanyClosureVersionEntity> versions = companyClosureVersionRepository.findAll().stream()
            .filter(version -> version.getCompanyClosureId().equals(id))
            .toList();

        final Instant now = Instant.now(clock);
        for (Map.Entry<LocalDate, CompanyClosureVersion> change : changesByOldValidFrom.entrySet()) {
            final CompanyClosureVersionEntity version = versions.stream()
                .filter(candidate -> change.getKey().equals(candidate.getValidFrom()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No version of company closure " + id + " starting at " + change.getKey()));
            final CompanyClosureVersion changed = change.getValue();
            requireNotBeforeCurrentYear(version.getValidFrom());
            requireNotBeforeCurrentYear(changed.validFrom());
            requireValid(changed.period(), changed.dayLength());
            requireTypeKept(version, changed.vacationTypeId());
            version.setPeriod(changed.period());
            version.setDayLength(changed.dayLength());
            version.setVacationTypeId(changed.vacationTypeId());
            version.setValidFrom(changed.validFrom());
            version.setLastModifiedAt(now);
            version.setLastModifiedBy(modifier);
        }

        final long distinctValidFroms = versions.stream().map(CompanyClosureVersionEntity::getValidFrom).distinct().count();
        if (distinctValidFroms < versions.size()) {
            throw new IllegalArgumentException("Two versions of company closure " + id + " would start at the same date.");
        }

        companyClosureVersionRepository.saveAll(versions);
        return true;
    }

    @Override
    @Transactional
    public void updateCompanyClosure(Long id, Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom,
                                     @Nullable CompanyClosureVersion newVersion, @Nullable Map<Locale, String> names,
                                     @Nullable Set<PersonId> excludedPersonIds, Person modifier) {
        // the calls run in the transaction of this method, a failing one rolls back the changes of the others
        final boolean versionsChanged = changeVersions(id, changesByOldValidFrom, modifier);
        final boolean versionAdded = newVersion != null
            && addVersion(id, newVersion.period(), newVersion.dayLength(), newVersion.validFrom(), newVersion.vacationTypeId(), modifier);
        if (names != null) {
            rename(id, names, modifier);
        }
        if (excludedPersonIds != null) {
            getEntity(id);
            selectExcludedPersons(id, excludedPersonIds, LocalDate.now(clock));
        }
        requireNoOverlap(id);
        // once for all changes, and only for changes that passed the check above
        if (versionsChanged || versionAdded) {
            applicationEventPublisher.publishEvent(new CompanyClosureChangedEvent(id));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompanyClosureEntry> getCompanyClosureEntries() {
        final LocalDate today = LocalDate.now(clock);
        final Map<Long, List<CompanyClosureVersion>> versionsByClosureId = versionsByClosureId();
        final Map<Long, List<CompanyClosureExclusion>> exclusionsByClosureId = exclusionsByClosureId();
        return companyClosureRepository.findAll().stream()
            .map(entity -> entryOf(entity, versionsByClosureId, exclusionsByClosureId))
            .sorted(comparing(entry -> entry.periodAt(today).start()))
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Person> lastModifierOfVersionAt(Long id, LocalDate date) {
        return versionValidAt(companyClosureVersionRepository.findAll(), id, date)
            .map(CompanyClosureVersionEntity::getLastModifiedBy);
    }

    @Override
    @Transactional
    public void lockCompanyClosures(Collection<Long> ids) {
        if (!ids.isEmpty()) {
            companyClosureRepository.lockByIds(ids);
        }
    }

    private CompanyClosureEntry entryOf(CompanyClosureEntity entity, Map<Long, List<CompanyClosureVersion>> versionsByClosureId,
                                        Map<Long, List<CompanyClosureExclusion>> exclusionsByClosureId) {
        final List<CompanyClosureVersion> versions = versionsByClosureId.getOrDefault(entity.getId(), List.of());
        final List<CompanyClosureExclusion> exclusions = exclusionsByClosureId.getOrDefault(entity.getId(), List.of());
        return new CompanyClosureEntry(entity.getId(), nameByLocale(entity), namesOf(entity), versions, entity.getLegacyDay(), exclusions);
    }

    /**
     * @return the versions of each closure sorted by {@code validFrom}, the initial version first
     */
    private Map<Long, List<CompanyClosureVersion>> versionsByClosureId() {
        return companyClosureVersionRepository.findAll().stream()
            .sorted(BY_VALID_FROM)
            .collect(groupingBy(CompanyClosureVersionEntity::getCompanyClosureId, mapping(CompanyClosureServiceImpl::toVersion, toList())));
    }

    private static CompanyClosureVersion toVersion(CompanyClosureVersionEntity version) {
        return new CompanyClosureVersion(version.getPeriod(), version.getDayLength(), version.getValidFrom(), version.getVacationTypeId());
    }

    @Override
    @Transactional
    public Long createCompanyClosure(CompanyClosurePeriod period, Map<Locale, String> names, DayLength dayLength, LocalDate validFrom,
                                     @Nullable Long vacationTypeId, Set<PersonId> excludedPersonIds, Person creator) {
        requireNotBeforeCurrentYear(validFrom);
        requireValid(period, dayLength);
        final Map<Locale, String> nameByLocale = requireName(names);

        final Instant now = Instant.now(clock);
        final CompanyClosureEntity entity = new CompanyClosureEntity();
        entity.setMonth(period.start().getMonthValue());
        entity.setDayOfMonth(period.start().getDayOfMonth());
        entity.setNameByLocale(nameByLocale);
        entity.setLastModifiedAt(now);
        entity.setLastModifiedBy(creator);
        final CompanyClosureEntity saved = companyClosureRepository.save(entity);

        final CompanyClosureVersionEntity version = new CompanyClosureVersionEntity();
        version.setCompanyClosureId(saved.getId());
        version.setPeriod(period);
        version.setDayLength(dayLength);
        version.setValidFrom(validFrom);
        version.setVacationTypeId(vacationTypeId);
        version.setLastModifiedAt(now);
        version.setLastModifiedBy(creator);
        companyClosureVersionRepository.save(version);
        selectExcludedPersons(saved.getId(), excludedPersonIds, validFrom);

        requireNoOverlap(saved.getId());
        applicationEventPublisher.publishEvent(new CompanyClosureChangedEvent(saved.getId()));
        return saved.getId();
    }

    private void rename(Long id, Map<Locale, String> names, Person modifier) {
        final Map<Locale, String> nameByLocale = requireName(names);
        final CompanyClosureEntity entity = getEntity(id);
        entity.setNameByLocale(nameByLocale);
        entity.setLastModifiedAt(Instant.now(clock));
        entity.setLastModifiedBy(modifier);
        companyClosureRepository.save(entity);
    }

    @EventListener(InitialDefaultSettingsSavedEvent.class)
    @Transactional
    void createDefaults() {
        if (companyClosureRepository.findAll().isEmpty()) {
            createDefault(MonthDay.of(DECEMBER, 24), "companyclosure.name.christmasEve");
            createDefault(MonthDay.of(DECEMBER, 31), "companyclosure.name.newYearsEve");
        }
    }

    /**
     * Keeps the closures of a deleted person and forgets only who changed them last.
     */
    @EventListener
    void forgetDeletedModifier(PersonDeletedEvent event) {
        final Person deletedPerson = event.person();

        final List<CompanyClosureEntity> closures = companyClosureRepository.findByLastModifiedBy(deletedPerson);
        closures.forEach(closure -> closure.setLastModifiedBy(null));
        companyClosureRepository.saveAll(closures);

        final List<CompanyClosureVersionEntity> versions = companyClosureVersionRepository.findByLastModifiedBy(deletedPerson);
        versions.forEach(version -> version.setLastModifiedBy(null));
        companyClosureVersionRepository.saveAll(versions);
    }

    private void createDefault(MonthDay monthDay, String messageKey) {
        final CompanyClosureEntity entity = new CompanyClosureEntity();
        entity.setMonth(monthDay.getMonthValue());
        entity.setDayOfMonth(monthDay.getDayOfMonth());
        entity.setMessageKey(messageKey);
        final CompanyClosureEntity saved = companyClosureRepository.save(entity);

        final CompanyClosureVersionEntity version = new CompanyClosureVersionEntity();
        version.setCompanyClosureId(saved.getId());
        version.setPeriod(CompanyClosurePeriod.of(monthDay));
        version.setDayLength(NOON);
        companyClosureVersionRepository.save(version);

        applicationEventPublisher.publishEvent(new CompanyClosureChangedEvent(saved.getId()));
    }

    /**
     * The name given by a user for the locale or its language (e.g. "de" for "de_DE"), the translation of the
     * message key if the closure has no names given by a user, a generic name otherwise.
     */
    private Function<Locale, String> nameByLocale(CompanyClosureEntity entity) {
        final Map<Locale, String> names = namesOf(entity);
        if (!names.isEmpty()) {
            return locale -> givenName(names, locale);
        }

        final String messageKey = entity.getMessageKey();
        return locale -> translatedName(messageKey, locale);
    }

    private String givenName(Map<Locale, String> names, Locale locale) {
        return ofNullable(names.get(locale))
            .or(() -> ofNullable(names.get(forLanguageTag(locale.getLanguage()))))
            .orElseGet(() -> messageSource.getMessage(NAME_FALLBACK_MESSAGE_KEY, new Object[]{}, locale));
    }

    private String translatedName(@Nullable String messageKey, Locale locale) {
        // an unknown message key, e.g. from a restored backup, must not break every page showing the closure
        final String message = messageKey == null ? null : messageSource.getMessage(messageKey, new Object[]{}, null, locale);
        return message != null ? message : messageSource.getMessage(NAME_FALLBACK_MESSAGE_KEY, new Object[]{}, locale);
    }

    /**
     * @return the names given by a user without blank ones, e.g. from a restored backup
     */
    private static Map<Locale, String> namesOf(CompanyClosureEntity entity) {
        final Map<Locale, String> nameByLocale = entity.getNameByLocale();
        return nameByLocale == null ? Map.of() : withoutBlankNames(nameByLocale);
    }

    private static Map<Locale, String> requireName(Map<Locale, String> names) {
        final Map<Locale, String> nameByLocale = withoutBlankNames(names);
        if (nameByLocale.isEmpty()) {
            throw new IllegalArgumentException("At least one name must not be blank.");
        }
        return nameByLocale;
    }

    private static Map<Locale, String> withoutBlankNames(Map<Locale, String> names) {
        final Map<Locale, String> nonBlankNames = names.entrySet().stream()
            .filter(entry -> hasText(entry.getValue()))
            .collect(toMap(Map.Entry::getKey, entry -> entry.getValue().strip()));
        return Map.copyOf(nonBlankNames);
    }

    private void requireNotBeforeCurrentYear(LocalDate validFrom) {
        if (validFrom == null || validFrom.isBefore(Year.now(clock).atDay(1))) {
            throw new IllegalArgumentException("validFrom " + validFrom + " must be given and must not be before the current year.");
        }
    }

    private CompanyClosureEntity getEntity(Long id) {
        return companyClosureRepository.findById(id)
            .orElseThrow(() -> new IllegalArgumentException("No company closure with id " + id));
    }

    private static void requireValid(CompanyClosurePeriod period, DayLength dayLength) {
        if (CompanyClosurePeriod.LEAP_DAY.equals(period.start()) || CompanyClosurePeriod.LEAP_DAY.equals(period.end())) {
            throw new IllegalArgumentException("A company closure starting or ending on " + CompanyClosurePeriod.LEAP_DAY + " does not exist every year.");
        }
        if (!period.allows(dayLength)) {
            throw new IllegalArgumentException("A company closure of several days closes whole days only.");
        }
    }

    /**
     * Two closures must not close the same day of the current year or later, earlier days are left as they are.
     */
    private void requireNoOverlap(Long id) {
        final LocalDate startOfYear = Year.now(clock).atDay(1);
        final List<CompanyClosureEntry> entries = entriesWithoutNames();
        final Optional<CompanyClosureEntry> changed = entries.stream()
            .filter(entry -> entry.id().equals(id))
            .findFirst();
        // a closure without versions closes no day
        if (changed.isEmpty()) {
            return;
        }
        for (CompanyClosureEntry other : entries) {
            if (!other.id().equals(id) && changed.get().overlaps(other, startOfYear)) {
                throw new IllegalArgumentException("Company closure " + id + " overlaps company closure " + other.id());
            }
        }
    }

    private static Optional<CompanyClosureVersionEntity> versionValidAt(List<CompanyClosureVersionEntity> versions, Long closureId, LocalDate date) {
        return versions.stream()
            .filter(version -> version.getCompanyClosureId().equals(closureId))
            .filter(version -> isValidAt(version, date))
            .max(BY_VALID_FROM);
    }

    private static boolean isValidAt(CompanyClosureVersionEntity version, LocalDate date) {
        return version.getValidFrom() == null || !version.getValidFrom().isAfter(date);
    }
}
