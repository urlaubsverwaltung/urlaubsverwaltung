package org.synyx.urlaubsverwaltung.companyvacation;

import org.slf4j.Logger;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureChangedEvent;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;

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
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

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
     * One event for the period valid today, with its days in the current year. A period over the new year ends in the
     * next year. Its days from 1 January of the current year on belong to the period that started last year, they get
     * an event of their own, see {@link #publishDaysFromNewYear(CompanyClosureEntry, String, int)}.
     */
    private void convertAndPublishCompanyEvent(CompanyClosureEntry entry) {
        final Optional<String> settingsSourceId = legacySettingsSourceId(entry);
        if (settingsSourceId.isEmpty()) {
            deleteLegacyEventOfDay(entry);
        }
        final String sourceId = settingsSourceId.orElse("company-closure-" + entry.id());

        final LocalDate today = LocalDate.now(clock);
        final int year = today.getYear();
        publishDaysFromNewYear(entry, sourceId, year);

        final CompanyClosurePeriod period = entry.periodAt(today);
        final LocalDate end = period.end().atYear(period.crossesNewYear() ? year + 1 : year);
        publishFromFirstClosedDay(entry, sourceId, period.start().atYear(year), end);
    }

    /**
     * The event of the period starting in the current year replaces the one of the period that started last year, on
     * 1 January at the latest. The days of the latter in the current year, from 1 January to its end, are published
     * with a source id of their own, as decided by the version valid on 1 January. Deleted for any other closure, as
     * a change may have ended a period over the new year.
     */
    private void publishDaysFromNewYear(CompanyClosureEntry entry, String sourceId, int year) {
        final LocalDate newYear = Year.of(year).atDay(1);
        final CompanyClosurePeriod period = entry.periodAt(newYear);
        if (period.crossesNewYear()) {
            publishFromFirstClosedDay(entry, sourceId + "-new-year", newYear, period.end().atYear(year));
        } else {
            publishDeleted(sourceId + "-new-year");
        }
    }

    /**
     * Publishes the days from the first closed one to the end, with the day length of the first one. A version may
     * start within the days, e.g. a closure created after its first day, so earlier days may be open. Deletes the event
     * if no day is closed.
     */
    private void publishFromFirstClosedDay(CompanyClosureEntry entry, String sourceId, LocalDate from, LocalDate end) {
        final Optional<LocalDate> firstClosedDay = from.datesUntil(end.plusDays(1))
            .filter(date -> entry.dayLengthOn(date) != ZERO)
            .findFirst();
        if (firstClosedDay.isEmpty()) {
            publishDeleted(sourceId);
        } else {
            final LocalDate start = firstClosedDay.get();
            final CompanyVacationPublishedEvent companyVacationPublishedEvent = new CompanyVacationPublishedEvent(sourceId, UUID.randomUUID(), Instant.now(), entry.dayLengthOn(start), start, end);
            applicationEventPublisher.publishEvent(companyVacationPublishedEvent);
            LOG.info("Published CompanyVacationPublishedEvent {}", companyVacationPublishedEvent);
        }
    }

    /**
     * Closures created before they covered a period were published per day with the source id of their day. Their
     * versions start on this day, unless the first version was moved since.
     * <p>
     * shortcut: deletes the source id of the first start on every publish, remove it with the month and day columns
     * of company_closure.
     */
    private void deleteLegacyEventOfDay(CompanyClosureEntry entry) {
        final MonthDay day = entry.versions().getFirst().period().start();
        publishDeleted(String.format("company-closure-%02d-%02d", day.getMonthValue(), day.getDayOfMonth()));
    }

    private void publishDeleted(String sourceId) {
        final CompanyVacationDeletedEvent companyVacationDeletedEvent = new CompanyVacationDeletedEvent(sourceId, UUID.randomUUID(), Instant.now());
        applicationEventPublisher.publishEvent(companyVacationDeletedEvent);
        LOG.info("Published CompanyVacationDeletedEvent {}", companyVacationDeletedEvent);
    }
}
