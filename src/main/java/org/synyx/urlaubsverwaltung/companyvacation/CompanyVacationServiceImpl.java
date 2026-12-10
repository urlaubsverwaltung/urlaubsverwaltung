package org.synyx.urlaubsverwaltung.companyvacation;

import org.slf4j.Logger;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureChangedEvent;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.Optional;
import java.util.UUID;

import static java.lang.invoke.MethodHandles.lookup;
import static java.time.Month.DECEMBER;
import static org.slf4j.LoggerFactory.getLogger;

@Service
class CompanyVacationServiceImpl implements CompanyVacationService {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    // legacy source ids of the first two company closure days, the extension already knows them
    private static final String SOURCE_ID_FOR_SETTINGS_CHRISTMAS_EVE = "settings-christmas-eve";
    private static final String SOURCE_ID_FOR_SETTINGS_NEW_YEARS_EVE = "settings-new-years-eve";

    private static final MonthDay CHRISTMAS_EVE = MonthDay.of(DECEMBER, 24);
    private static final MonthDay NEW_YEARS_EVE = MonthDay.of(DECEMBER, 31);

    private final CompanyClosureService companyClosureService;
    private final Clock clock;
    private final ApplicationEventPublisher applicationEventPublisher;

    CompanyVacationServiceImpl(
        CompanyClosureService companyClosureService,
        Clock clock,
        ApplicationEventPublisher applicationEventPublisher
    ) {
        this.companyClosureService = companyClosureService;
        this.clock = clock;
        this.applicationEventPublisher = applicationEventPublisher;
    }

    @EventListener
    void handleCompanyClosureChangedEvent(CompanyClosureChangedEvent event) {
        LOG.info("Received CompanyClosureChangedEvent {}", event);
        companyClosureService.getCompanyClosureEntries().stream()
            .filter(entry -> entry.id().equals(event.id()))
            .forEach(this::convertAndPublishCompanyEvent);
    }

    @Override
    public void publishCompanyEvents() {
        LOG.info("Publishing all company vacation events based on company closures");
        companyClosureService.getCompanyClosureEntries().forEach(this::convertAndPublishCompanyEvent);
        LOG.info("Published all company vacation events based on company closures");
    }

    /**
     * The first two closures keep the source id of the settings they replaced, the extension already knows them. Only
     * these closures, provided by the application, have an initial version without "valid from".
     */
    private static Optional<String> legacySettingsSourceId(CompanyClosureEntry entry) {
        final CompanyClosureVersion firstVersion = entry.versions().getFirst();
        final MonthDay firstStart = firstVersion.period().start();
        if (firstVersion.validFrom() != null) {
            return Optional.empty();
        } else if (CHRISTMAS_EVE.equals(firstStart)) {
            return Optional.of(SOURCE_ID_FOR_SETTINGS_CHRISTMAS_EVE);
        } else if (NEW_YEARS_EVE.equals(firstStart)) {
            return Optional.of(SOURCE_ID_FOR_SETTINGS_NEW_YEARS_EVE);
        }
        return Optional.empty();
    }

    /**
     * Publishes the closed days of the current and the next year, so a closure is known before its year starts. Each
     * year gets source ids of its own, ending with the year: an event for the next year must neither replace nor delete
     * the one of the current year.
     */
    private void convertAndPublishCompanyEvent(CompanyClosureEntry entry) {
        final Optional<String> settingsSourceId = legacySettingsSourceId(entry);
        if (settingsSourceId.isEmpty()) {
            deleteLegacyEventOfDay(entry);
        }
        final String sourceId = settingsSourceId.orElse("company-closure-" + entry.id());
        deleteLegacyEventsWithoutYear(sourceId);

        final LocalDate today = LocalDate.now(clock);
        publishYear(entry, sourceId, today.getYear(), today);
        publishYear(entry, sourceId, today.getYear() + 1, today);
    }

    /**
     * One event for the closed days of the year, ending on 31 December at the latest. The days from 1 January on of a
     * period over the new year get an event of their own, see
     * {@link #publishDaysFromNewYear(CompanyClosureEntry, String, int)}.
     */
    private void publishYear(CompanyClosureEntry entry, String sourceId, int year, LocalDate today) {
        final String yearSourceId = sourceId + "-" + year;
        final LocalDate afterDaysFromNewYear = publishDaysFromNewYear(entry, sourceId, year);
        closedDays(entry, afterDaysFromNewYear, today).ifPresentOrElse(
            closed -> publish(entry, yearSourceId, closed.startDate(), closed.endDate()),
            () -> publishDeleted(yearSourceId));
    }

    /**
     * The days of the year of a period that started the year before are published with a source id of their own: the
     * first run of closed days of the year, if it starts within the period valid on 1 January. Each day is decided
     * by the version valid on it, like {@link #closedDays(CompanyClosureEntry, LocalDate, LocalDate)}. Deleted for any
     * other closure, as a change may have ended a period over the new year.
     *
     * @return the first day after these days, 1 January without them
     */
    private LocalDate publishDaysFromNewYear(CompanyClosureEntry entry, String sourceId, int year) {
        final String newYearSourceId = sourceId + "-new-year-" + year;
        final LocalDate newYear = Year.of(year).atDay(1);
        final CompanyClosurePeriod period = entry.periodAt(newYear);
        final Optional<DateRange> days = closedDays(entry, newYear, newYear)
            .filter(closed -> period.crossesNewYear() && !closed.startDate().isAfter(period.end().atYear(year)));
        days.ifPresentOrElse(
            closed -> publish(entry, newYearSourceId, closed.startDate(), closed.endDate()),
            () -> publishDeleted(newYearSourceId));
        return days.map(closed -> closed.endDate().plusDays(1)).orElse(newYear);
    }

    /**
     * Each day is decided by the version valid on it, so a version may move or shorten the period within the year. An
     * event carries one run of days with the same day length: the next one is published, or the last one once all have
     * ended. A run ends on 31 December at the latest, the days of the next year belong to the events of that year.
     *
     * @param from first day of the year to look at
     * @return the first and the last day of the run, empty if no day from {@code from} to the end of its year is closed
     */
    private static Optional<DateRange> closedDays(CompanyClosureEntry entry, LocalDate from, LocalDate today) {
        DateRange closed = null;
        LocalDate date = from;
        while (date.getYear() == from.getYear() && (closed == null || closed.endDate().isBefore(today))) {
            final DayLength dayLength = entry.closedDayLengthOn(date);
            if (dayLength.isZero()) {
                date = date.plusDays(1);
                continue;
            }
            LocalDate end = date;
            while (end.plusDays(1).getYear() == from.getYear() && entry.closedDayLengthOn(end.plusDays(1)) == dayLength) {
                end = end.plusDays(1);
            }
            closed = new DateRange(date, end);
            date = end.plusDays(1);
        }
        return Optional.ofNullable(closed);
    }

    /**
     * Publishes the days with the day length of the first one.
     */
    private void publish(CompanyClosureEntry entry, String sourceId, LocalDate start, LocalDate end) {
        final CompanyVacationPublishedEvent companyVacationPublishedEvent = new CompanyVacationPublishedEvent(sourceId, UUID.randomUUID(), Instant.now(), entry.closedDayLengthOn(start), start, end);
        applicationEventPublisher.publishEvent(companyVacationPublishedEvent);
        LOG.info("Published CompanyVacationPublishedEvent {}", companyVacationPublishedEvent);
    }

    /**
     * Closures created before they covered a period were published per day with the source id of their day.
     * <p>
     * shortcut: deletes the source id of the legacy day on every publish, remove it with the month and day columns
     * of company_closure.
     */
    private void deleteLegacyEventOfDay(CompanyClosureEntry entry) {
        final MonthDay day = entry.legacyDay();
        if (day != null) {
            publishDeleted(String.format("company-closure-%02d-%02d", day.getMonthValue(), day.getDayOfMonth()));
        }
    }

    /**
     * Before the next year was published, the events of the current year had source ids without year.
     * <p>
     * shortcut: deletes them on every publish, remove it once every installation published with years.
     */
    private void deleteLegacyEventsWithoutYear(String sourceId) {
        publishDeleted(sourceId);
        publishDeleted(sourceId + "-new-year");
    }

    private void publishDeleted(String sourceId) {
        final CompanyVacationDeletedEvent companyVacationDeletedEvent = new CompanyVacationDeletedEvent(sourceId, UUID.randomUUID(), Instant.now());
        applicationEventPublisher.publishEvent(companyVacationDeletedEvent);
        LOG.info("Published CompanyVacationDeletedEvent {}", companyVacationDeletedEvent);
    }
}
