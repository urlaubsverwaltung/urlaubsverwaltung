package org.synyx.urlaubsverwaltung.csv;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.web.FilterPeriod;

import java.time.LocalDate;

import static ch.qos.logback.classic.Level.INFO;
import static org.assertj.core.api.Assertions.assertThat;

class CsvExportLogTest {

    private final CsvExportLog sut = new CsvExportLog();

    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        logger = (Logger) LoggerFactory.getLogger(CsvExportLog.class);
        // because of global test logging level WARN
        logger.setLevel(INFO);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
    }

    @Test
    void logsWhoDownloadedWhichExportOfWhichPeriodWithHowManyRows() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(42L);
        final FilterPeriod period = new FilterPeriod(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));

        sut.downloaded("sickdays", person, period, 37);

        assertThat(appender.list)
            .extracting(ILoggingEvent::getFormattedMessage, ILoggingEvent::getLevel)
            .containsExactly(Tuple.tuple("CSV export \"sickdays\" by person 42 for 2026-01-01..2026-12-31, 37 rows", INFO));
    }
}
