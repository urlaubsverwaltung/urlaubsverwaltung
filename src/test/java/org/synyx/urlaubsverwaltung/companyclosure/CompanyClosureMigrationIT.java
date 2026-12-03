package org.synyx.urlaubsverwaltung.companyclosure;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.time.MonthDay;
import java.util.List;

import static java.time.Month.DECEMBER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;

/**
 * Verifies the data migration SQL of {@code changelog-6.24.0-add-company-closure.xml}: the working duration of the
 * settings is converted into the inverse closed day length. And the one of
 * {@code changelog-6.28.0-company-closure-period.xml}: the day of a closure becomes the period of each version.
 */
@SpringBootTest
@Transactional
class CompanyClosureMigrationIT extends SingleTenantTestContainersBase {

    // kept in sync with the "add-company-closure--migrate-settings" changeset
    private static final String MIGRATION_SQL = """
          INSERT INTO company_closure (tenant_id, id, month, day_of_month, message_key)
          SELECT tenant_id, nextval('company_closure_id_seq'), 12, 24, 'companyclosure.name.christmasEve' FROM settings;

          INSERT INTO company_closure (tenant_id, id, month, day_of_month, message_key)
          SELECT tenant_id, nextval('company_closure_id_seq'), 12, 31, 'companyclosure.name.newYearsEve' FROM settings;

          INSERT INTO company_closure_version (tenant_id, id, company_closure_id, day_length, valid_from)
          SELECT
            company_closure.tenant_id,
            nextval('company_closure_version_id_seq'),
            company_closure.id,
            CASE
              WHEN company_closure.day_of_month = 24 THEN
                CASE settings.working_duration_for_christmas_eve WHEN 'FULL' THEN 'ZERO' WHEN 'NOON' THEN 'MORNING' WHEN 'ZERO' THEN 'FULL' ELSE 'NOON' END
              ELSE
                CASE settings.working_duration_for_new_years_eve WHEN 'FULL' THEN 'ZERO' WHEN 'NOON' THEN 'MORNING' WHEN 'ZERO' THEN 'FULL' ELSE 'NOON' END
            END,
            NULL
          FROM company_closure
          JOIN settings ON settings.tenant_id IS NOT DISTINCT FROM company_closure.tenant_id
          WHERE company_closure.month = 12 AND company_closure.day_of_month IN (24, 31);
        """;

    // kept in sync with the "company-closure-period" changeset
    private static final String PERIOD_MIGRATION_SQL = """
          UPDATE company_closure_version
          SET start_month        = company_closure.month,
              start_day_of_month = company_closure.day_of_month,
              end_month          = company_closure.month,
              end_day_of_month   = company_closure.day_of_month
          FROM company_closure
          WHERE company_closure.id = company_closure_version.company_closure_id;
        """;

    @Autowired
    private CompanyClosureRepository companyClosureRepository;

    @Autowired
    private CompanyClosureVersionRepository companyClosureVersionRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void migratesWorkingDurationAsInverseClosure() {
        migrate("FULL", "ZERO");
        assertMigrated(ZERO, FULL);
    }

    @Test
    void migratesMorningToClosedNoon() {
        migrate("MORNING", "NOON");
        assertMigrated(NOON, MORNING);
    }

    @Test
    void migratesMissingValueToDefault() {
        migrate(null, null);
        assertMigrated(NOON, NOON);
    }

    @Test
    void copiesDayOfClosureToPeriodOfEachVersion() {
        migrateSettings(null, null);
        jdbcTemplate.update("""
            INSERT INTO company_closure_version (tenant_id, id, company_closure_id, day_length, valid_from)
            SELECT tenant_id, nextval('company_closure_version_id_seq'), id, 'FULL', DATE '2027-01-01'
            FROM company_closure WHERE day_of_month = 24
            """);
        jdbcTemplate.execute(PERIOD_MIGRATION_SQL);

        final Long christmasEveId = closureIdOf(24);
        assertThat(companyClosureVersionRepository.findAll())
            .filteredOn(version -> version.getCompanyClosureId().equals(christmasEveId))
            .extracting(CompanyClosureVersionEntity::getPeriod)
            .containsExactly(
                CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24)),
                CompanyClosurePeriod.of(MonthDay.of(DECEMBER, 24)));
    }

    private void migrate(String christmasEve, String newYearsEve) {
        migrateSettings(christmasEve, newYearsEve);
        jdbcTemplate.execute(PERIOD_MIGRATION_SQL);
    }

    private void migrateSettings(String christmasEve, String newYearsEve) {
        // executed immediately, default rows would collide with the inserts below
        jdbcTemplate.update("DELETE FROM company_closure_version");
        jdbcTemplate.update("DELETE FROM company_closure");
        // the schema of 6.24.0 had no period, the transaction of the test rolls this back
        jdbcTemplate.execute("""
            ALTER TABLE company_closure_version
              ALTER COLUMN start_month DROP NOT NULL,
              ALTER COLUMN start_day_of_month DROP NOT NULL,
              ALTER COLUMN end_month DROP NOT NULL,
              ALTER COLUMN end_day_of_month DROP NOT NULL
            """);
        jdbcTemplate.update(
            "UPDATE settings SET working_duration_for_christmas_eve = ?, working_duration_for_new_years_eve = ?",
            christmasEve, newYearsEve);
        jdbcTemplate.execute(MIGRATION_SQL);
    }

    private void assertMigrated(DayLength christmasEve, DayLength newYearsEve) {
        assertThat(companyClosureRepository.findAll())
            .extracting(CompanyClosureEntity::getMonth, CompanyClosureEntity::getDayOfMonth, CompanyClosureEntity::getMessageKey)
            .containsExactlyInAnyOrder(
                tuple(12, 24, "companyclosure.name.christmasEve"),
                tuple(12, 31, "companyclosure.name.newYearsEve"));

        assertThat(versionOf(24)).isEqualTo(christmasEve);
        assertThat(versionOf(31)).isEqualTo(newYearsEve);
    }

    private DayLength versionOf(int dayOfMonth) {
        final Long closureId = closureIdOf(dayOfMonth);
        final List<CompanyClosureVersionEntity> versions = companyClosureVersionRepository.findAll().stream()
            .filter(version -> version.getCompanyClosureId().equals(closureId))
            .toList();
        assertThat(versions).hasSize(1);
        assertThat(versions.getFirst().getValidFrom()).isNull();
        assertThat(versions.getFirst().getPeriod()).isEqualTo(CompanyClosurePeriod.of(MonthDay.of(DECEMBER, dayOfMonth)));
        return versions.getFirst().getDayLength();
    }

    private Long closureIdOf(int dayOfMonth) {
        return companyClosureRepository.findAll().stream()
            .filter(closure -> closure.getDayOfMonth() == dayOfMonth)
            .findFirst().orElseThrow().getId();
    }
}
