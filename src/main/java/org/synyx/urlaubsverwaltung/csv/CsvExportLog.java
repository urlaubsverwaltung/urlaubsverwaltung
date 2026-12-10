package org.synyx.urlaubsverwaltung.csv;

import org.slf4j.Logger;
import org.springframework.stereotype.Component;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.web.FilterPeriod;

import static java.lang.invoke.MethodHandles.lookup;
import static org.slf4j.LoggerFactory.getLogger;

/**
 * Logs every download of a CSV export, so that it can be traced who exported which data. The log names the person
 * by id only, never the persons in the export.
 */
@Component
public class CsvExportLog {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    /**
     * @param export short name of the export, e.g. {@code sickdays}
     * @param person the person who downloaded the export
     * @param period the period of the export
     * @param rows   the number of persons in the export
     */
    public void downloaded(String export, Person person, FilterPeriod period, int rows) {
        LOG.info("CSV export \"{}\" by person {} for {}..{}, {} rows", export, person.getId(), period.startDate(), period.endDate(), rows);
    }
}
