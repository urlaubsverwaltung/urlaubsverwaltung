package org.synyx.urlaubsverwaltung.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;
import org.synyx.urlaubsverwaltung.application.vacationtype.CustomVacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.ProvidedVacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeLabel;

import java.util.List;
import java.util.Locale;

import static java.util.Locale.GERMAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeColor.YELLOW;
import static org.synyx.urlaubsverwaltung.settings.AbsenceTypeSettingsDtoMapper.mapToAbsenceTypeItemSettingDto;

@ExtendWith(MockitoExtension.class)
class AbsenceTypeSettingsDtoMapperTest {

    @Mock
    private MessageSource messageSource;

    @Test
    void mapToAbsenceTypeItemSettingDtoTest() {

        when(messageSource.getMessage("messageKey", new Object[]{}, GERMAN)).thenReturn("label");

        final VacationType<?> vacationType = ProvidedVacationType.builder(messageSource)
            .color(YELLOW)
            .id(42L)
            .active(true)
            .requiresApprovalToApply(false)
            .messageKey("messageKey")
            .category(HOLIDAY)
            .build();

        List<VacationType<?>> vacationTypes = List.of(vacationType);
        final AbsenceTypeSettingsDto absenceTypeSettingsDto = mapToAbsenceTypeItemSettingDto(vacationTypes, GERMAN);

        assertThat(absenceTypeSettingsDto.getItems())
            .extracting(
                AbsenceTypeSettingsItemDto::getColor,
                AbsenceTypeSettingsItemDto::getId,
                AbsenceTypeSettingsItemDto::isActive,
                AbsenceTypeSettingsItemDto::isRequiresApprovalToApply,
                AbsenceTypeSettingsItemDto::getLabel,
                AbsenceTypeSettingsItemDto::getCategory)
            .contains(tuple(YELLOW, 42L, true, false, "label", HOLIDAY));
    }

    @Test
    void fillsMissingTranslationsForExistingCustomTypesWithoutLosingLabels() {

        final Locale slovenian = Locale.forLanguageTag("sl");
        final Locale french = Locale.FRENCH;
        final CustomVacationType legacy = CustomVacationType.builder(messageSource)
            .labels(List.of(new VacationTypeLabel(GERMAN, "Sonderurlaub"), new VacationTypeLabel(french, "Congé")))
            .build();
        final CustomVacationType translated = CustomVacationType.builder(messageSource)
            .labels(List.of(new VacationTypeLabel(GERMAN, "Urlaub"), new VacationTypeLabel(slovenian, "Dopust")))
            .build();

        final AbsenceTypeSettingsDto settings = mapToAbsenceTypeItemSettingDto(List.of(legacy, translated), GERMAN);

        assertThat(settings.getItems().get(0).getLabels()).containsExactly(
            new AbsenceTypeSettingsItemLabelDto(GERMAN, "Sonderurlaub"),
            new AbsenceTypeSettingsItemLabelDto(Locale.forLanguageTag("de-AT"), ""),
            new AbsenceTypeSettingsItemLabelDto(Locale.ENGLISH, ""),
            new AbsenceTypeSettingsItemLabelDto(Locale.forLanguageTag("el"), ""),
            new AbsenceTypeSettingsItemLabelDto(slovenian, ""),
            new AbsenceTypeSettingsItemLabelDto(french, "Congé")
        );
        assertThat(settings.getItems().get(1).getLabels())
            .contains(new AbsenceTypeSettingsItemLabelDto(slovenian, "Dopust"))
            .hasSize(SupportedLanguages.values().length);
    }

    @Test
    void exposesTranslationFieldsForCustomTypesWithoutPersistedLabels() {

        final CustomVacationType vacationType = CustomVacationType.builder(messageSource).labels(List.of()).build();
        when(messageSource.getMessage("vacationtype.label.fallback", new Object[]{}, GERMAN)).thenReturn("Absence");

        final AbsenceTypeSettingsDto settings = mapToAbsenceTypeItemSettingDto(List.of(vacationType), GERMAN);

        assertThat(settings.getItems().getFirst().getLabels())
            .hasSize(SupportedLanguages.values().length)
            .contains(new AbsenceTypeSettingsItemLabelDto(Locale.forLanguageTag("sl"), ""));
    }
}
