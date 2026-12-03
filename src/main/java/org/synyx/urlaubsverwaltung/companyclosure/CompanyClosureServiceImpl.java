package org.synyx.urlaubsverwaltung.companyclosure;

import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.period.DateLimits;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonDeletedEvent;
import org.synyx.urlaubsverwaltung.settings.InitialDefaultSettingsSavedEvent;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import static java.time.Month.DECEMBER;
import static java.time.Month.FEBRUARY;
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
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

@Service
class CompanyClosureServiceImpl implements CompanyClosureService {

    private static final String NAME_FALLBACK_MESSAGE_KEY = "absences.overview.company-closure";

    private static final Comparator<CompanyClosureVersionEntity> BY_VALID_FROM =
        comparing(CompanyClosureVersionEntity::getValidFrom, nullsFirst(naturalOrder()));

    private static final MonthDay LEAP_DAY = MonthDay.of(FEBRUARY, 29);

    private final CompanyClosureRepository companyClosureRepository;
    private final CompanyClosureVersionRepository companyClosureVersionRepository;
    private final Clock clock;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final MessageSource messageSource;

    CompanyClosureServiceImpl(CompanyClosureRepository companyClosureRepository,
                              CompanyClosureVersionRepository companyClosureVersionRepository,
                              Clock clock, ApplicationEventPublisher applicationEventPublisher,
                              MessageSource messageSource) {
        this.companyClosureRepository = companyClosureRepository;
        this.companyClosureVersionRepository = companyClosureVersionRepository;
        this.clock = clock;
        this.applicationEventPublisher = applicationEventPublisher;
        this.messageSource = messageSource;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompanyClosure> getCompanyClosures(LocalDate from, LocalDate to) {
        DateLimits.requireCalculableDuration(new DateRange(from, to));

        final List<CompanyClosureEntry> entries = entriesWithoutNames();
        final List<ClosedDay> closedDays = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            for (CompanyClosureEntry entry : entries) {
                final DayLength dayLength = entry.dayLengthOn(date);
                if (dayLength != ZERO) {
                    closedDays.add(new ClosedDay(entry.id(), date, dayLength));
                }
            }
        }
        // only closures within the range need their names, most ranges contain none
        if (closedDays.isEmpty()) {
            return List.of();
        }

        final Map<Long, Function<Locale, String>> nameByLocaleByClosureId = companyClosureRepository.findAll().stream()
            .collect(toMap(CompanyClosureEntity::getId, this::nameByLocale));
        return closedDays.stream()
            .map(closedDay -> closedDay.toCompanyClosure(nameByLocaleByClosureId))
            .toList();
    }

    private record ClosedDay(Long closureId, LocalDate date, DayLength dayLength) {
        CompanyClosure toCompanyClosure(Map<Long, Function<Locale, String>> nameByLocaleByClosureId) {
            return new CompanyClosure(date, dayLength, nameByLocaleByClosureId.get(closureId));
        }
    }

    /**
     * @return the closures with their versions only, for computations that need no names
     */
    private List<CompanyClosureEntry> entriesWithoutNames() {
        return versionsByClosureId().entrySet().stream()
            .map(CompanyClosureServiceImpl::withoutNames)
            .toList();
    }

    private static CompanyClosureEntry withoutNames(Map.Entry<Long, List<CompanyClosureVersion>> versionsByClosureId) {
        return new CompanyClosureEntry(versionsByClosureId.getKey(), locale -> "", Map.of(), versionsByClosureId.getValue());
    }

    @Override
    @Transactional
    public void changeCompanyClosure(Long id, CompanyClosurePeriod period, DayLength dayLength, LocalDate validFrom, Person modifier) {
        addVersion(id, period, dayLength, validFrom, modifier);
        requireNoOverlap(id);
    }

    private void addVersion(Long id, CompanyClosurePeriod period, DayLength dayLength, LocalDate validFrom, Person modifier) {
        requireNotBeforeCurrentYear(validFrom);
        requireValid(period, dayLength);
        final CompanyClosureEntity entity = getEntity(id);

        final List<CompanyClosureVersionEntity> versions = companyClosureVersionRepository.findAll();
        final Optional<CompanyClosureVersionEntity> sameValidFrom = versions.stream()
            .filter(version -> isVersionValidFrom(version, entity.getId(), validFrom))
            .findFirst();

        final CompanyClosureVersionEntity version;
        if (sameValidFrom.isPresent()) {
            version = sameValidFrom.get();
        } else {
            final Optional<CompanyClosureVersionEntity> validBefore = versionValidAt(versions, entity.getId(), validFrom);
            if (validBefore.isPresent() && isSame(validBefore.get(), period, dayLength)) {
                return;
            }
            version = new CompanyClosureVersionEntity();
            version.setCompanyClosureId(entity.getId());
            version.setValidFrom(validFrom);
        }
        if (isSame(version, period, dayLength)) {
            return;
        }
        version.setPeriod(period);
        version.setDayLength(dayLength);
        version.setLastModifiedAt(Instant.now(clock));
        version.setLastModifiedBy(modifier);
        companyClosureVersionRepository.save(version);
        applicationEventPublisher.publishEvent(new CompanyClosureChangedEvent(id));
    }

    private static boolean isSame(CompanyClosureVersionEntity version, CompanyClosurePeriod period, DayLength dayLength) {
        return dayLength.equals(version.getDayLength()) && period.equals(version.getPeriod());
    }

    @Override
    @Transactional
    public void changeCompanyClosureVersions(Long id, Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom, Person modifier) {
        changeVersions(id, changesByOldValidFrom, modifier);
        requireNoOverlap(id);
    }

    private void changeVersions(Long id, Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom, Person modifier) {
        if (changesByOldValidFrom.isEmpty()) {
            return;
        }
        final CompanyClosureEntity entity = getEntity(id);
        final List<CompanyClosureVersionEntity> versions = companyClosureVersionRepository.findAll().stream()
            .filter(version -> version.getCompanyClosureId().equals(entity.getId()))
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
            version.setPeriod(changed.period());
            version.setDayLength(changed.dayLength());
            version.setValidFrom(changed.validFrom());
            version.setLastModifiedAt(now);
            version.setLastModifiedBy(modifier);
        }

        final long distinctValidFroms = versions.stream().map(CompanyClosureVersionEntity::getValidFrom).distinct().count();
        if (distinctValidFroms < versions.size()) {
            throw new IllegalArgumentException("Two versions of company closure " + id + " would start at the same date.");
        }

        companyClosureVersionRepository.saveAll(versions);
        applicationEventPublisher.publishEvent(new CompanyClosureChangedEvent(id));
    }

    @Override
    @Transactional
    public void updateCompanyClosure(Long id, Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom,
                                     @Nullable CompanyClosureVersion newVersion, @Nullable Map<Locale, String> names,
                                     Person modifier) {
        // the calls run in the transaction of this method, a failing one rolls back the changes of the others
        changeVersions(id, changesByOldValidFrom, modifier);
        if (newVersion != null) {
            addVersion(id, newVersion.period(), newVersion.dayLength(), newVersion.validFrom(), modifier);
        }
        if (names != null) {
            rename(id, names, modifier);
        }
        requireNoOverlap(id);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CompanyClosureEntry> getCompanyClosureEntries() {
        final LocalDate today = LocalDate.now(clock);
        final Map<Long, List<CompanyClosureVersion>> versionsByClosureId = versionsByClosureId();
        return companyClosureRepository.findAll().stream()
            .map(entity -> entryOf(entity, versionsByClosureId))
            .sorted(comparing(entry -> entry.periodAt(today).start()))
            .toList();
    }

    private CompanyClosureEntry entryOf(CompanyClosureEntity entity, Map<Long, List<CompanyClosureVersion>> versionsByClosureId) {
        final List<CompanyClosureVersion> versions = versionsByClosureId.getOrDefault(entity.getId(), List.of());
        final MonthDay legacyDay = entity.getMonth() == null || entity.getDayOfMonth() == null
            ? null
            : MonthDay.of(entity.getMonth(), entity.getDayOfMonth());
        return new CompanyClosureEntry(entity.getId(), nameByLocale(entity), namesOf(entity), versions, legacyDay);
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
        return new CompanyClosureVersion(version.getPeriod(), version.getDayLength(), version.getValidFrom());
    }

    private static boolean isVersionValidFrom(CompanyClosureVersionEntity version, Long closureId, LocalDate validFrom) {
        return version.getCompanyClosureId().equals(closureId) && validFrom.equals(version.getValidFrom());
    }

    @Override
    @Transactional
    public void createCompanyClosure(CompanyClosurePeriod period, Map<Locale, String> names, DayLength dayLength, LocalDate validFrom, Person creator) {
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
        version.setLastModifiedAt(now);
        version.setLastModifiedBy(creator);
        companyClosureVersionRepository.save(version);

        requireNoOverlap(saved.getId());
        applicationEventPublisher.publishEvent(new CompanyClosureChangedEvent(saved.getId()));
    }

    @Override
    @Transactional
    public void renameCompanyClosure(Long id, Map<Locale, String> names, Person modifier) {
        rename(id, names, modifier);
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
        return companyClosureRepository.findAll().stream()
            .filter(closure -> closure.getId().equals(id))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("No company closure with id " + id));
    }

    private static void requireValid(CompanyClosurePeriod period, DayLength dayLength) {
        if (LEAP_DAY.equals(period.start()) || LEAP_DAY.equals(period.end())) {
            throw new IllegalArgumentException("A company closure starting or ending on " + LEAP_DAY + " does not exist every year.");
        }
        if (!period.isSingleDay() && (dayLength == MORNING || dayLength == NOON)) {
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
