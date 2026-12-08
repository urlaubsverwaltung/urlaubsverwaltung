package org.synyx.urlaubsverwaltung.settings;

import de.focus_shift.launchpad.api.HasLaunchpad;
import jakarta.validation.Valid;
import org.springframework.context.MessageSource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.Errors;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.synyx.urlaubsverwaltung.application.specialleave.SpecialLeaveSettingsItem;
import org.synyx.urlaubsverwaltung.application.specialleave.SpecialLeaveSettingsService;
import org.synyx.urlaubsverwaltung.application.vacationtype.CustomVacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeColor;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeLabel;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeUpdate;
import org.synyx.urlaubsverwaltung.search.HasPersonSearch;
import org.synyx.urlaubsverwaltung.search.PersonSearchUiFragmentSupplier;
import org.synyx.urlaubsverwaltung.search.PersonSuggestionUrlStrategy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static java.util.function.Predicate.not;
import static java.util.stream.Collectors.toList;
import static org.synyx.urlaubsverwaltung.security.SecurityRules.IS_OFFICE;
import static org.synyx.urlaubsverwaltung.settings.AbsenceTypeSettingsDtoMapper.mapToAbsenceTypeItemSettingDto;
import static org.synyx.urlaubsverwaltung.settings.SpecialLeaveSettingsDtoMapper.mapToSpecialLeaveSettingsItems;

@Controller
@RequestMapping("/web/settings/absence-types")
public class SettingsAbsenceTypesViewController implements HasLaunchpad, HasPersonSearch {

    private final SettingsService settingsService;
    private final VacationTypeService vacationTypeService;
    private final SpecialLeaveSettingsService specialLeaveSettingsService;
    private final SettingsAbsenceTypesDtoValidator validator;
    private final PersonSuggestionUrlStrategy defaultPersonSuggestionUrlStrategy;
    private final PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier;
    private final MessageSource messageSource;

    SettingsAbsenceTypesViewController(
        SettingsService settingsService,
        VacationTypeService vacationTypeService,
        SpecialLeaveSettingsService specialLeaveService,
        SettingsAbsenceTypesDtoValidator validator,
        PersonSuggestionUrlStrategy defaultPersonSuggestionUrlStrategy,
        PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier,
        MessageSource messageSource
    ) {
        this.settingsService = settingsService;
        this.vacationTypeService = vacationTypeService;
        this.specialLeaveSettingsService = specialLeaveService;
        this.validator = validator;
        this.defaultPersonSuggestionUrlStrategy = defaultPersonSuggestionUrlStrategy;
        this.personSearchUiFragmentSupplier = personSearchUiFragmentSupplier;
        this.messageSource = messageSource;
    }

    @Override
    public PersonSuggestionUrlStrategy personSuggestionUrlStrategy() {
        return defaultPersonSuggestionUrlStrategy;
    }

    @Override
    public PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier() {
        return personSearchUiFragmentSupplier;
    }

    @GetMapping
    @PreAuthorize(IS_OFFICE)
    public String settingsDetails(Model model, Locale locale) {

        final Settings settings = settingsService.getSettings();
        final SettingsAbsenceTypesDto dto = settingsToDto(settings, locale);

        model.addAttribute("settings", dto);

        return "settings/absence-types/settings_absence_types";
    }

    @PostMapping(params = "add-absence-type")
    @PreAuthorize(IS_OFFICE)
    public String addNewAbsenceType(@ModelAttribute("settings") SettingsAbsenceTypesDto settingsDto,
                                    @RequestHeader(name = "Turbo-Frame", required = false) String turboFrame,
                                    Model model) {

        dropRemovedAbsenceTypes(settingsDto);

        final AbsenceTypeSettingsItemDto newAbsenceType = new AbsenceTypeSettingsItemDto();
        newAbsenceType.setActive(false);
        newAbsenceType.setLabel(null);
        newAbsenceType.setCategory(VacationCategory.OTHER);
        newAbsenceType.setLabels(List.of(
            new AbsenceTypeSettingsItemLabelDto(Locale.GERMAN, ""),
            new AbsenceTypeSettingsItemLabelDto(Locale.forLanguageTag("de-AT"), ""),
            new AbsenceTypeSettingsItemLabelDto(Locale.ENGLISH, ""),
            new AbsenceTypeSettingsItemLabelDto(Locale.forLanguageTag("el"), ""),
            new AbsenceTypeSettingsItemLabelDto(Locale.forLanguageTag("sl"), "")
        ));
        newAbsenceType.setRequiresApprovalToApply(true);
        newAbsenceType.setRequiresApprovalToCancel(true);
        newAbsenceType.setVisibleToEveryone(false);
        newAbsenceType.setColor(VacationTypeColor.YELLOW);

        final List<AbsenceTypeSettingsItemDto> absenceTypes = new ArrayList<>(settingsDto.getAbsenceTypeSettings().getItems());

        if ("frame-absence-type".equals(turboFrame)) {
            model.addAttribute("newAbsenceType", newAbsenceType);
            model.addAttribute("newAbsenceTypeIndex", absenceTypes.size());
            model.addAttribute("frameNewAbsenceTypeRequested", true);
            return "settings/absence-types/absence-types::#frame-absence-type";
        }

        absenceTypes.add(newAbsenceType);
        settingsDto.getAbsenceTypeSettings().setItems(absenceTypes);

        model.addAttribute("settings", settingsDto);

        return "settings/absence-types/settings_absence_types";
    }

    @PostMapping
    @PreAuthorize(IS_OFFICE)
    public String settingsSaved(@Valid @ModelAttribute("settings") SettingsAbsenceTypesDto settingsDto, Errors errors,
                                Model model, RedirectAttributes redirectAttributes) {

        dropRemovedAbsenceTypes(settingsDto);

        validator.validate(settingsDto, errors);

        if (errors.hasErrors()) {
            model.addAttribute("settings", settingsDto);
            model.addAttribute("errors", errors);
            return "settings/absence-types/settings_absence_types";
        }

        final List<VacationTypeUpdate> vacationTypeUpdates = settingsDto.getAbsenceTypeSettings().getItems()
            .stream()
            .filter(dto -> dto.getId() != null)
            .map(SettingsAbsenceTypesViewController::absenceTypeDtoToVacationTypeUpdate)
            .toList();
        vacationTypeService.updateVacationTypes(vacationTypeUpdates);

        final List<VacationType<?>> newVacationTypes = settingsDto.getAbsenceTypeSettings().getItems()
            .stream()
            .filter(dto -> dto.getId() == null)
            .map(dto -> customVacationType(dto, messageSource))
            .collect(toList());
        vacationTypeService.createVacationTypes(newVacationTypes);

        final SpecialLeaveSettingsDto specialLeaveSettingsDto = settingsDto.getSpecialLeaveSettings();
        final List<SpecialLeaveSettingsItem> specialLeaveSettingsItems = mapToSpecialLeaveSettingsItems(specialLeaveSettingsDto.getSpecialLeaveSettingsItems());
        specialLeaveSettingsService.saveAll(specialLeaveSettingsItems);

        redirectAttributes.addFlashAttribute("success", true);

        return "redirect:/web/settings/absence-types";
    }

    private SettingsAbsenceTypesDto settingsToDto(Settings settings, Locale locale) {
        final SettingsAbsenceTypesDto dto = new SettingsAbsenceTypesDto();
        dto.setId(settings.getId());
        dto.setAbsenceTypeSettings(absenceTypeItemSettingDto(locale));
        dto.setSpecialLeaveSettings(getSpecialLeaveSettingsDto());
        return dto;
    }

    private AbsenceTypeSettingsDto absenceTypeItemSettingDto(Locale locale) {
        final List<VacationType<?>> allVacationTypes = vacationTypeService.getAllVacationTypes();
        return mapToAbsenceTypeItemSettingDto(allVacationTypes, locale);
    }

    private SpecialLeaveSettingsDto getSpecialLeaveSettingsDto() {
        final List<SpecialLeaveSettingsItem> specialLeaveSettingsItems = specialLeaveSettingsService.getSpecialLeaveSettings();
        return SpecialLeaveSettingsDtoMapper.mapToSpecialLeaveSettingsDto(specialLeaveSettingsItems);
    }

    /**
     * An absence type that has not been persisted yet can be removed in the browser without a round trip - its
     * row simply disappears. That leaves a gap in the indexed request parameters (e.g.
     * {@code absenceTypeSettings.items[1]}) which the data binder materialises as an empty item. Drop those.
     *
     * <p>A row that was rendered but left blank always posts its label translations, so it survives this filter
     * and is still rejected by the validator.</p>
     */
    private static void dropRemovedAbsenceTypes(SettingsAbsenceTypesDto settingsDto) {
        final AbsenceTypeSettingsDto absenceTypeSettings = settingsDto.getAbsenceTypeSettings();
        absenceTypeSettings.setItems(
            absenceTypeSettings.getItems().stream()
                .filter(not(SettingsAbsenceTypesViewController::isRemovedAbsenceType))
                .toList()
        );
    }

    private static boolean isRemovedAbsenceType(AbsenceTypeSettingsItemDto item) {
        return item.getId() == null && item.getLabels() == null;
    }

    private static VacationTypeUpdate absenceTypeDtoToVacationTypeUpdate(AbsenceTypeSettingsItemDto absenceTypeSettingsItemDto) {
        // editing labels is only possible for CustomVacationTypes yet. Not for ProvidedVacationTypes.

        final List<VacationTypeLabel> labels = Optional.ofNullable(absenceTypeSettingsItemDto.getLabels())
            .map(SettingsAbsenceTypesViewController::toVacationTypeLabels)
            .orElse(null);

        return new VacationTypeUpdate(
            absenceTypeSettingsItemDto.getId(),
            absenceTypeSettingsItemDto.isActive(),
            absenceTypeSettingsItemDto.isRequiresApprovalToApply(),
            absenceTypeSettingsItemDto.isRequiresApprovalToCancel(),
            absenceTypeSettingsItemDto.getColor(),
            absenceTypeSettingsItemDto.isVisibleToEveryone(),
            labels
        );
    }

    private static VacationType<?> customVacationType(AbsenceTypeSettingsItemDto absenceTypeSettingsItemDto, MessageSource messageSource) {
        return CustomVacationType.builder(messageSource)
            .active(absenceTypeSettingsItemDto.isActive())
            .category(VacationCategory.OTHER)
            .requiresApprovalToApply(absenceTypeSettingsItemDto.isRequiresApprovalToApply())
            .requiresApprovalToCancel(absenceTypeSettingsItemDto.isRequiresApprovalToCancel())
            .color(absenceTypeSettingsItemDto.getColor())
            .visibleToEveryone(absenceTypeSettingsItemDto.isVisibleToEveryone())
            .labels(toVacationTypeLabels(absenceTypeSettingsItemDto.getLabels()))
            .build();
    }

    private static List<VacationTypeLabel> toVacationTypeLabels(List<AbsenceTypeSettingsItemLabelDto> labelDtos) {
        return labelDtos
            .stream()
            .map(SettingsAbsenceTypesViewController::vacationTypeLabel)
            .toList();
    }

    private static VacationTypeLabel vacationTypeLabel(AbsenceTypeSettingsItemLabelDto labelDto) {
        return new VacationTypeLabel(labelDto.getLocale(), labelDto.getLabel());
    }
}
