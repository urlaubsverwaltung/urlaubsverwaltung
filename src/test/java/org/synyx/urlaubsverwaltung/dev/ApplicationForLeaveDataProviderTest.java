package org.synyx.urlaubsverwaltung.dev;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticMessageSource;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationInteractionService;
import org.synyx.urlaubsverwaltung.application.application.ApplicationService;
import org.synyx.urlaubsverwaltung.application.vacationtype.ProvidedVacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.person.Person;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static java.time.Month.MAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;

@ExtendWith(MockitoExtension.class)
class ApplicationForLeaveDataProviderTest {

    @Mock
    private ApplicationInteractionService applicationInteractionService;
    @Mock
    private ApplicationService applicationService;
    @Mock
    private DurationChecker durationChecker;
    @Mock
    private VacationTypeService vacationTypeService;

    @Test
    void appliesForAHolidayTypeOtherThanTheCompanyVacation() {
        final StaticMessageSource messageSource = new StaticMessageSource();
        final VacationType<?> holiday = ProvidedVacationType.builder(messageSource).id(1L).category(HOLIDAY).messageKey("application.data.vacationType.holiday").build();
        final VacationType<?> companyVacation = ProvidedVacationType.builder(messageSource).id(2L).category(HOLIDAY).messageKey(ProvidedVacationType.COMPANY_VACATION_MESSAGE_KEY).build();
        when(vacationTypeService.getAllVacationTypes()).thenReturn(List.of(holiday, companyVacation));

        final Person person = new Person();
        final LocalDate day = LocalDate.of(2026, MAY, 4);
        when(durationChecker.startAndEndDatesAreInCurrentYear(day, day)).thenReturn(true);
        when(durationChecker.doesPersonWork(person, day, day)).thenReturn(true);
        when(applicationInteractionService.apply(any(), eq(person), any())).thenAnswer(returnsFirstArg());

        final Optional<Application> application = new ApplicationForLeaveDataProvider(applicationInteractionService, applicationService, durationChecker, vacationTypeService)
            .createWaitingApplication(person, HOLIDAY, FULL, day, day);

        assertThat(application).map(Application::getVacationType).contains(holiday);
    }
}
