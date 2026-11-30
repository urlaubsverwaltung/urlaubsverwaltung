package org.synyx.urlaubsverwaltung.extension.sicknote;

import de.focus_shift.urlaubsverwaltung.extension.api.sicknote.DayLength;
import de.focus_shift.urlaubsverwaltung.extension.api.sicknote.SickNoteCreatedEventDTO;
import de.focus_shift.urlaubsverwaltung.extension.api.sicknote.SickNotePeriodDTO;
import de.focus_shift.urlaubsverwaltung.extension.api.tenancy.TenantSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNote;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteCreatedEvent;

import java.time.Instant;
import java.time.LocalDate;

import static java.time.Month.OCTOBER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.TestDataCreator.createPerson;
import static org.synyx.urlaubsverwaltung.TestDataCreator.createSickNote;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;

@ExtendWith(MockitoExtension.class)
class SickNoteEventHandlerExtensionTest {

    @Mock
    private TenantSupplier tenantSupplier;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @InjectMocks
    private SickNoteEventHandlerExtension sut;

    @Captor
    private ArgumentCaptor<SickNoteCreatedEventDTO> argumentCaptor;

    @Test
    void ensurePeriodsAreSentAtMidnightUtc() {

        final Person person = createPerson("muster");
        person.setId(1L);

        final SickNote sickNote = SickNote.builder(createSickNote(person, LocalDate.of(2026, OCTOBER, 19), LocalDate.of(2026, OCTOBER, 23), FULL))
            .id(42L)
            .aubStartDate(LocalDate.of(2026, OCTOBER, 20))
            .aubEndDate(LocalDate.of(2026, OCTOBER, 22))
            .build();

        when(tenantSupplier.get()).thenReturn("default");

        sut.on(SickNoteCreatedEvent.of(sickNote));

        verify(applicationEventPublisher).publishEvent(argumentCaptor.capture());

        final SickNoteCreatedEventDTO result = argumentCaptor.getValue();
        assertThat(result.period()).isEqualTo(SickNotePeriodDTO.builder()
            .startDate(Instant.parse("2026-10-19T00:00:00Z"))
            .endDate(Instant.parse("2026-10-23T00:00:00Z"))
            .dayLength(DayLength.FULL)
            .build());
        assertThat(result.medicalCertificatePeriod()).isEqualTo(SickNotePeriodDTO.builder()
            .startDate(Instant.parse("2026-10-20T00:00:00Z"))
            .endDate(Instant.parse("2026-10-22T00:00:00Z"))
            .build());
    }
}
