package org.synyx.urlaubsverwaltung.extension.backup.restore;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.synyx.urlaubsverwaltung.application.application.ApplicationEntity;
import org.synyx.urlaubsverwaltung.application.application.ApplicationImportService;
import org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentImportService;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeEntity;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeImportService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntity;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureImportService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersionEntity;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureExceptionImportService;
import org.synyx.urlaubsverwaltung.extension.backup.model.ApplicationBackupDTO;
import org.synyx.urlaubsverwaltung.extension.backup.model.CompanyClosureDTO;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * A backup written before closures had an absence type: without the id and exceptions of a closure, the absence type
 * of a version and the closure of an application.
 */
@ExtendWith(MockitoExtension.class)
class BackupBeforeCompanyVacationRestoreTest {

    private static final String COMPANY_CLOSURES = """
        [{"month": 12, "dayOfMonth": 24, "messageKey": "companyclosure.name.christmasEve", "names": null, "lastModifiedAt": null,
          "externalIdOfLastModifier": null, "versions": [
            {"dayLength": "NOON", "start": "--12-24", "end": "--12-24", "validFrom": null, "lastModifiedAt": null, "externalIdOfLastModifier": null},
            {"dayLength": "FULL", "start": "--12-24", "end": "--12-26", "validFrom": "2027-01-01", "lastModifiedAt": "2026-11-06T10:00:00Z", "externalIdOfLastModifier": null}]}]
        """;

    private static final String APPLICATIONS = """
        {"vacationTypes": [{"id": 10000, "active": true, "vacationTypeCategory": "HOLIDAY", "requiresApprovalToApply": true,
           "requiresApprovalToCancel": true, "color": "YELLOW", "visibleToEveryone": false, "customType": false,
           "messageKey": "application.data.vacationType.holiday", "labels": {"de": "Erholungsurlaub"}}],
         "applications": [{"id": 1, "personExternalId": "user", "applierExternalId": "user", "bossExternalId": null,
           "cancellerExternalId": null, "twoStageApproval": false, "startDate": "2025-01-09", "endDate": "2025-01-11",
           "startTime": null, "endTime": null, "vacationTypeId": 10000, "dayLength": "FULL", "reason": "Urlaub",
           "holidayReplacements": [], "address": null, "applicationDate": "2025-01-05", "cancelDate": null, "editedDate": null,
           "remindDate": null, "applicationStatus": "WAITING", "teamInformed": false, "hours": "PT0S",
           "upcomingHolidayReplacementNotificationSend": null, "upcomingApplicationsReminderSend": null, "applicationComments": []}]}
        """;

    @Mock
    private CompanyClosureImportService companyClosureImportService;
    @Mock
    private CompanyClosureExceptionImportService companyClosureExceptionImportService;
    @Mock
    private PersonService personService;
    @Mock
    private ApplicationCommentImportService applicationCommentImportService;
    @Mock
    private ApplicationImportService applicationImportService;
    @Mock
    private VacationTypeImportService vacationTypeImportService;

    private JsonMapper jsonMapper;

    @BeforeEach
    void setUp() {
        final AtomicReference<JsonMapper> mapper = new AtomicReference<>();
        new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
            .run(context -> mapper.set(context.getBean(JsonMapper.class)));
        jsonMapper = mapper.get();
    }

    @Test
    void restoresCompanyClosuresWithoutTypeIdAndExceptions() {
        final List<CompanyClosureDTO> closures = jsonMapper.readValue(COMPANY_CLOSURES, new TypeReference<>() {});
        when(companyClosureImportService.importCompanyClosure(any(), any())).thenAnswer(invocation -> invocation.getArgument(0));
        final CompanyClosureRestoreService sut = new CompanyClosureRestoreService(companyClosureImportService, companyClosureExceptionImportService, personService);

        final Map<Long, Long> newClosureIdByOldId = sut.restore(closures, Map.of());
        sut.restoreExceptions(closures, newClosureIdByOldId, Map.of());

        assertThat(newClosureIdByOldId).isEmpty();
        @SuppressWarnings("unchecked")
        final ArgumentCaptor<List<CompanyClosureVersionEntity>> versions = ArgumentCaptor.forClass(List.class);
        verify(companyClosureImportService).importCompanyClosure(any(CompanyClosureEntity.class), versions.capture());
        assertThat(versions.getValue()).hasSize(2).extracting(CompanyClosureVersionEntity::getVacationTypeId).containsOnlyNulls();
        verifyNoInteractions(companyClosureExceptionImportService);
    }

    @Test
    void restoresApplicationsWithoutCompanyClosure() {
        final ApplicationBackupDTO applications = jsonMapper.readValue(APPLICATIONS, ApplicationBackupDTO.class);
        when(vacationTypeImportService.importVacationType(any())).thenAnswer(invocation -> {
            final VacationTypeEntity vacationType = invocation.getArgument(0);
            vacationType.setId(1L);
            return vacationType;
        });
        when(personService.getPersonByUsername("user")).thenReturn(Optional.of(new Person("user", "Muster", "Marlene", "user@example.org")));
        when(applicationImportService.importApplication(any())).thenAnswer(invocation -> invocation.getArgument(0));
        final ApplicationRestoreService sut = new ApplicationRestoreService(applicationCommentImportService, applicationImportService, vacationTypeImportService, personService);

        sut.restoreApplications(applications, sut.restoreVacationTypes(applications), Map.of());

        final ArgumentCaptor<ApplicationEntity> application = ArgumentCaptor.forClass(ApplicationEntity.class);
        verify(applicationImportService).importApplication(application.capture());
        assertThat(application.getValue().getCompanyClosureId()).isNull();
    }
}
