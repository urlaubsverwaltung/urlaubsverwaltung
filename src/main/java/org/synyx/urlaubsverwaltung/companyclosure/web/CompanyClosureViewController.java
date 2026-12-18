package org.synyx.urlaubsverwaltung.companyclosure.web;

import de.focus_shift.launchpad.api.HasLaunchpad;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.MessageSource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureExclusion;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureService;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService;
import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService.Impact;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.search.HasPersonSearch;
import org.synyx.urlaubsverwaltung.search.PersonSearchUiFragmentSupplier;
import org.synyx.urlaubsverwaltung.search.PersonSuggestionUrlStrategy;
import org.synyx.urlaubsverwaltung.settings.SupportedLanguages;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static java.lang.String.CASE_INSENSITIVE_ORDER;
import static java.util.Collections.max;
import static java.util.Collections.min;
import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.Comparator.nullsLast;
import static java.util.Comparator.reverseOrder;
import static java.util.function.Function.identity;
import static java.util.function.Predicate.not;
import static java.util.stream.Collectors.toCollection;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.util.StringUtils.hasText;
import static org.springframework.validation.BindingResult.MODEL_KEY_PREFIX;
import static org.synyx.urlaubsverwaltung.application.vacationtype.VacationCategory.HOLIDAY;
import static org.synyx.urlaubsverwaltung.period.DayLength.FULL;
import static org.synyx.urlaubsverwaltung.period.DayLength.MORNING;
import static org.synyx.urlaubsverwaltung.period.DayLength.NOON;
import static org.synyx.urlaubsverwaltung.period.DayLength.ZERO;
import static org.synyx.urlaubsverwaltung.security.SecurityRules.IS_BOSS_OR_OFFICE;
import static org.synyx.urlaubsverwaltung.web.HotwiredTurboConstants.TURBO_FRAME_HEADER;

/**
 * Controller to manage company closures ("Betriebsruhe") - yearly recurring periods in which the company is closed
 * for everybody.
 */
@Controller
@RequestMapping("/web/company-closure")
class CompanyClosureViewController implements HasLaunchpad, HasPersonSearch {

    private static final String FORM_VIEW = "companyclosure/company_closure_form";
    private static final String REDIRECT_TO_LIST = "redirect:/web/company-closure";
    private static final String COMPANY_CLOSURE = "companyClosure";
    private static final String MIN_VALID_FROM = "minValidFrom";
    /**
     * the most years the timeline of the list shows at once, a manipulated url cannot make it render more
     */
    private static final int MAX_SHOWN_YEARS = 10;
    /**
     * id of the turbo-frame of the list with the filter, the timeline and the link to the year before it
     */
    private static final String TIMELINE_TURBO_FRAME = "frame-company-closure-timeline";
    /**
     * id of the turbo-frame with the persons to exclude, rendered again by a search
     */
    private static final String EXCLUDED_PERSONS_TURBO_FRAME = "frame-company-closure-excluded-persons";
    /**
     * The options of the form in the order they are shown: in two columns the half days share the first one.
     */
    private static final List<DayLength> DAY_LENGTHS = List.of(FULL, MORNING, NOON, ZERO);

    private final CompanyClosureService companyClosureService;
    private final CompanyClosureFormValidator validator;
    private final CompanyClosureApplicationService companyClosureApplicationService;
    private final PersonService personService;
    private final VacationTypeService vacationTypeService;
    private final PersonSuggestionUrlStrategy defaultPersonSuggestionUrlStrategy;
    private final PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier;
    private final MessageSource messageSource;
    private final Clock clock;

    CompanyClosureViewController(CompanyClosureService companyClosureService, CompanyClosureFormValidator validator,
                                 CompanyClosureApplicationService companyClosureApplicationService,
                                 PersonService personService, VacationTypeService vacationTypeService,
                                 PersonSuggestionUrlStrategy defaultPersonSuggestionUrlStrategy,
                                 PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier,
                                 MessageSource messageSource, Clock clock) {
        this.companyClosureService = companyClosureService;
        this.validator = validator;
        this.companyClosureApplicationService = companyClosureApplicationService;
        this.personService = personService;
        this.vacationTypeService = vacationTypeService;
        this.defaultPersonSuggestionUrlStrategy = defaultPersonSuggestionUrlStrategy;
        this.personSearchUiFragmentSupplier = personSearchUiFragmentSupplier;
        this.messageSource = messageSource;
        this.clock = clock;
    }

    @Override
    public PersonSuggestionUrlStrategy personSuggestionUrlStrategy() {
        return defaultPersonSuggestionUrlStrategy;
    }

    @Override
    public PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier() {
        return personSearchUiFragmentSupplier;
    }

    /**
     * Shows the closures from the point of view of time: the days they close and the changes of their versions, the
     * latest first.
     *
     * @param closureId the closure to show alone, all closures without one
     * @param years     the earliest and the latest of them are the range of years to show, all years between them
     *                  included, e.g. {@code year=2024&year=2027} or {@code year=2024,2027}. Without years the range
     *                  goes from the current year to the next one or to the year of the latest change. The range
     *                  ends after {@value #MAX_SHOWN_YEARS} years at the latest, counted from its earliest year.
     */
    @PreAuthorize(IS_BOSS_OR_OFFICE)
    @GetMapping
    public String showCompanyClosures(@RequestParam(name = "closure", required = false) Long closureId,
                                      @RequestParam(name = "year", required = false) List<Integer> years,
                                      @RequestHeader(name = TURBO_FRAME_HEADER, required = false) String turboFrame,
                                      Model model, Locale locale) {

        final LocalDate today = LocalDate.now(clock);
        final Year currentYear = Year.from(today);
        final List<CompanyClosureEntry> entries = companyClosureService.getCompanyClosureEntries();
        final List<CompanyClosureEntry> shownEntries = entries.stream()
            .filter(entry -> isShown(entry, closureId))
            .toList();
        final boolean yearsGiven = years != null && !years.isEmpty();
        final Year from = yearsGiven ? Year.of(min(years)) : currentYear;
        final Year latest = yearsGiven ? Year.of(max(years)) : lastYearOf(shownEntries, currentYear);
        final Year to = earliestOf(latest, lastShownYearFrom(from));
        final List<CompanyClosureTimelineYear> timeline = CompanyClosureTimeline.of(shownEntries, from, to, today,
            vacationTypesById(), excludedPersonNames(shownEntries), locale, false);
        final List<CompanyClosureFilterDto> filters = entries.stream()
            .map(entry -> toFilter(entry, locale))
            .toList();

        model.addAttribute("timeline", timeline);
        model.addAttribute("closureFilters", filters);
        model.addAttribute("selectedClosureId", closureId);
        // the range of the url to keep when choosing another closure, none keeps the default range of that closure
        model.addAttribute("yearRange", yearsGiven ? List.of(from.getValue(), to.getValue()) : List.of());
        final Year earlierYear = from.minusYears(1);
        model.addAttribute("earlierYearRange", List.of(earlierYear.getValue(), earliestOf(to, lastShownYearFrom(earlierYear)).getValue()));
        // as text, a number argument of a message gets a grouping separator, e.g. "2.025"
        model.addAttribute("earlierYear", earlierYear.toString());

        if (TIMELINE_TURBO_FRAME.equals(turboFrame)) {
            return "companyclosure/company_closure_list::#" + TIMELINE_TURBO_FRAME;
        }
        return "companyclosure/company_closure_list";
    }

    /**
     * @return the last year of a range of at most {@value #MAX_SHOWN_YEARS} years starting with the given one
     */
    private static Year lastShownYearFrom(Year from) {
        return from.plusYears(MAX_SHOWN_YEARS - 1L);
    }

    private static Year earliestOf(Year year, Year other) {
        return year.isBefore(other) ? year : other;
    }

    private static boolean isShown(CompanyClosureEntry entry, Long closureId) {
        return closureId == null || entry.id().equals(closureId);
    }

    private static CompanyClosureFilterDto toFilter(CompanyClosureEntry entry, Locale locale) {
        return new CompanyClosureFilterDto(entry.id(), entry.name(locale));
    }

    /**
     * @return the year after the current one, or the year of the latest change if it is later
     */
    private static Year lastYearOf(List<CompanyClosureEntry> entries, Year currentYear) {
        final Year nextYear = currentYear.plusYears(1);
        return entries.stream()
            .map(CompanyClosureEntry::validFroms)
            .flatMap(List::stream)
            .map(Year::from)
            .filter(nextYear::isBefore)
            .max(naturalOrder())
            .orElse(nextYear);
    }

    /**
     * @return every absence type by its id, also inactive ones a version may still refer to
     */
    private Map<Long, VacationType<?>> vacationTypesById() {
        return vacationTypeService.getAllVacationTypes().stream()
            .collect(toMap(VacationType::getId, identity()));
    }

    @PreAuthorize(IS_BOSS_OR_OFFICE)
    @GetMapping("/new")
    public String newCompanyClosureForm(Model model, Locale locale) {

        // a rejected form comes back with its errors by the redirect
        if (!model.containsAttribute(COMPANY_CLOSURE)) {
            final List<CompanyClosureNameFormDto> emptyNames = Arrays.stream(SupportedLanguages.values())
                .map(CompanyClosureViewController::emptyNameForm)
                .toList();
            final CompanyClosureFormDto form = new CompanyClosureFormDto();
            form.setNames(emptyNames);
            form.setDayLength(FULL);
            form.setValidFrom(LocalDate.now(clock));
            model.addAttribute(COMPANY_CLOSURE, form);
        }
        addFormModel(model, locale, holidayTypes());

        return FORM_VIEW;
    }

    @PreAuthorize(IS_BOSS_OR_OFFICE)
    @PostMapping("/new")
    public String createCompanyClosure(@ModelAttribute(COMPANY_CLOSURE) CompanyClosureFormDto form, BindingResult errors,
                                       RedirectAttributes redirectAttributes, Locale locale) {

        validator.validateNew(form, errors);
        if (errors.hasErrors()) {
            keepFormWithErrors(form, errors, redirectAttributes);
            return "redirect:/web/company-closure/new";
        }

        final Person signedInUser = personService.getSignedInUser();
        final Long id = companyClosureService.createCompanyClosure(form.getPeriod().toPeriod(), form.getNameByLocale(),
            form.getDayLength(), form.getValidFrom(), form.getVacationTypeId(), form.excludedPersonIds(), signedInUser);
        if (form.getVacationTypeId() != null) {
            companyClosureApplicationService.syncEntry(id, signedInUser, Year.now(clock).atDay(1));
        }
        redirectAttributes.addFlashAttribute("createdCompanyClosureName", form.nameFor(locale));

        return REDIRECT_TO_LIST;
    }

    @PreAuthorize(IS_BOSS_OR_OFFICE)
    @GetMapping("/{id}/edit")
    public String editCompanyClosureForm(@PathVariable("id") Long id, Model model, Locale locale) {

        final CompanyClosureEntry entry = getEntry(id);

        // a rejected form comes back with its errors by the redirect
        if (!model.containsAttribute(COMPANY_CLOSURE)) {
            // the new version starts with period and day length valid today and without "valid from", so saving
            // changed names keeps the versions as they are
            final LocalDate today = LocalDate.now(clock);
            final CompanyClosureFormDto form = new CompanyClosureFormDto();
            form.setNames(namesOf(entry));
            form.setPeriod(new CompanyClosurePeriodFormDto(entry.periodAt(today)));
            form.setDayLength(entry.dayLengthAt(today));
            form.setVacationTypeId(entry.vacationTypeIdAt(today).orElse(null));
            form.setVersions(editableVersionsOf(entry));
            form.setExcludedPersons(idsOf(entry.excludedPersonIds()));
            model.addAttribute(COMPANY_CLOSURE, form);
        }
        addEditModel(model, entry, locale);

        return FORM_VIEW;
    }

    @PreAuthorize(IS_BOSS_OR_OFFICE)
    @PostMapping("/{id}/edit")
    public String updateCompanyClosure(@PathVariable("id") Long id,
                                       @ModelAttribute(COMPANY_CLOSURE) CompanyClosureFormDto form, BindingResult errors,
                                       RedirectAttributes redirectAttributes, Locale locale) {

        final CompanyClosureEntry entry = getEntry(id);

        validator.validateEdit(entry, form, errors);
        if (errors.hasErrors()) {
            keepFormWithErrors(form, errors, redirectAttributes);
            return "redirect:/web/company-closure/%d/edit".formatted(entry.id());
        }

        final Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom = form.changesByOldValidFrom(entry);
        final LocalDate today = LocalDate.now(clock);
        final CompanyClosureVersion newVersion = form.hasNewVersion(entry, today)
            ? form.toNewVersion()
            : null;
        // unchanged names keep the translations of a closure provided by the application
        final Map<Locale, String> names = form.getNameByLocale().equals(nameByLocaleOf(entry))
            ? null
            : form.getNameByLocale();
        final Person signedInUser = personService.getSignedInUser();
        companyClosureService.updateCompanyClosure(entry.id(), changesByOldValidFrom, newVersion, names, form.excludedPersonIds(), signedInUser);
        syncApplications(entry, getEntry(entry.id()), signedInUser);
        redirectAttributes.addFlashAttribute("updatedCompanyClosureName", form.nameFor(locale));

        return REDIRECT_TO_LIST;
    }

    /**
     * Shows the persons to exclude whose name contains the query, the persons chosen so far stay chosen. Renders only
     * the turbo-frame of the persons when it is asked for, the whole form otherwise.
     *
     * @param id identifies the closure to change, {@code null} for a new closure
     */
    @PreAuthorize(IS_BOSS_OR_OFFICE)
    @PostMapping(value = {"/new", "/{id}/edit"}, params = "do-person-search")
    public String searchPersonsToExclude(@PathVariable(name = "id", required = false) Long id,
                                         @ModelAttribute(COMPANY_CLOSURE) CompanyClosureFormDto form,
                                         @RequestParam(name = "excludedPersonQuery", defaultValue = "") String query,
                                         @RequestHeader(name = TURBO_FRAME_HEADER, required = false) String turboFrame,
                                         Model model, Locale locale) {
        // an unknown closure is not found, also when only the persons are asked for
        final CompanyClosureEntry entry = id == null ? null : getEntry(id);
        if (EXCLUDED_PERSONS_TURBO_FRAME.equals(turboFrame)) {
            addPersonsToExclude(form, query, model);
            return FORM_VIEW + "::#" + EXCLUDED_PERSONS_TURBO_FRAME;
        }
        if (entry == null) {
            addFormModel(model, locale, holidayTypes());
        } else {
            addEditModel(model, entry, locale);
        }
        addPersonsToExclude(form, query, model);
        return FORM_VIEW;
    }

    /**
     * Adds the persons whose name contains the query: the active ones and the chosen ones that are inactive now, the
     * chosen first. The chosen persons the query leaves out stay in the form as hidden values.
     */
    private void addPersonsToExclude(CompanyClosureFormDto form, String query, Model model) {
        final List<Long> chosen = form.getExcludedPersons();
        final List<Person> candidates = new ArrayList<>(personService.getActivePersons());
        if (!chosen.isEmpty()) {
            personService.getAllPersonsByIds(chosen.stream().map(PersonId::new).toList()).stream()
                .filter(person -> !candidates.contains(person))
                .forEach(candidates::add);
        }
        final Comparator<Person> chosenFirst = comparing(person -> !chosen.contains(person.getId()));
        final List<Person> shown = candidates.stream()
            .filter(person -> matches(person, query))
            .sorted(chosenFirst.thenComparing(Person::getNiceName, CASE_INSENSITIVE_ORDER))
            .toList();
        final Set<Long> shownIds = shown.stream().map(Person::getId).collect(toSet());
        final List<Long> hidden = chosen.stream().filter(not(shownIds::contains)).sorted().toList();

        model.addAttribute("personsToExclude", shown);
        model.addAttribute("hiddenExcludedPersons", hidden);
        model.addAttribute("excludedPersonQuery", query);
    }

    private static boolean matches(Person person, String query) {
        return !hasText(query) || person.getNiceName().toLowerCase().contains(query.strip().toLowerCase());
    }

    private static List<Long> idsOf(Set<PersonId> personIds) {
        return personIds.stream()
            .map(PersonId::value)
            .sorted()
            .toList();
    }

    /**
     * The form is shown again by a redirect to its own url, so reloading the page neither submits the form again
     * nor leads to the url the form was sent to. Form and errors are handed over as flash attributes.
     */
    private static void keepFormWithErrors(CompanyClosureFormDto form, BindingResult errors, RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute(COMPANY_CLOSURE, form);
        redirectAttributes.addFlashAttribute(MODEL_KEY_PREFIX + COMPANY_CLOSURE, errors);
    }

    /**
     * Renders the impact of the new closure of the form while it is filled in: the vacation days of every person before
     * and after it. Saving still creates the applications of the persons whose days do not suffice.
     *
     * @param sufficient whether to render only the entries with enough days, which are loaded once they are shown
     */
    @PreAuthorize(IS_BOSS_OR_OFFICE)
    @GetMapping("/new/impact")
    public String newCompanyClosureImpact(@ModelAttribute(COMPANY_CLOSURE) CompanyClosureFormDto form, BindingResult errors,
                                          @RequestParam(name = "sufficient", defaultValue = "false") boolean sufficient,
                                          HttpServletRequest request, Model model) {

        validator.validateNew(form, errors);
        if (isValidApartFromNames(errors)) {
            addImpact(validator.resultingEntry(form), Year.now(clock).atDay(1), model);
        } else {
            addImpact("company-closure.impact.incomplete", List.of(), model);
        }
        return impactView(sufficient, request, model);
    }

    /**
     * Renders the impact of the changes of the form while it is filled in, see {@link #newCompanyClosureImpact}.
     */
    @PreAuthorize(IS_BOSS_OR_OFFICE)
    @GetMapping("/{id}/edit/impact")
    public String editCompanyClosureImpact(@PathVariable("id") Long id,
                                           @ModelAttribute(COMPANY_CLOSURE) CompanyClosureFormDto form, BindingResult errors,
                                           @RequestParam(name = "sufficient", defaultValue = "false") boolean sufficient,
                                           HttpServletRequest request, Model model) {

        final CompanyClosureEntry entry = getEntry(id);
        validator.validateEdit(entry, form, errors);
        if (isValidApartFromNames(errors)) {
            final CompanyClosureEntry resulting = validator.resultingEntry(entry, form);
            final LocalDate createFrom = givesAVersionAType(entry, resulting) ? Year.now(clock).atDay(1) : LocalDate.now(clock);
            addImpact(resulting, createFrom, model);
        } else {
            addImpact("company-closure.impact.incomplete", List.of(), model);
        }
        return impactView(sufficient, request, model);
    }

    /**
     * The names do not change the days a closure needs, the impact is shown before they are entered.
     */
    private static boolean isValidApartFromNames(BindingResult errors) {
        return errors.getErrorCount() == errors.getFieldErrorCount("names");
    }

    private void addImpact(CompanyClosureEntry resulting, LocalDate createFrom, Model model) {
        if (!hasType(resulting)) {
            addImpact("company-closure.impact.noType", List.of(), model);
            return;
        }
        final List<Impact> impact = companyClosureApplicationService.impact(resulting, createFrom);
        final boolean anyShort = impact.stream().anyMatch(Impact::isShort);
        addImpact(anyShort ? "company-closure.impact.short" : "company-closure.impact.enough", impact, model);
    }

    private static void addImpact(String messageKey, List<Impact> impact, Model model) {
        model.addAttribute("impactMessage", messageKey);
        model.addAttribute("shortPersons", impact.stream().filter(Impact::isShort).map(Impact::person).distinct().count());
        model.addAttribute("shortImpact", impact.stream().filter(Impact::isShort).map(CompanyClosureImpactDto::of).toList());
        model.addAttribute("sufficientImpact", impact.stream().filter(entry -> !entry.isShort()).map(CompanyClosureImpactDto::of).toList());
    }

    /**
     * The entries with enough days are most of the persons and collapsed, they are loaded once they are shown.
     */
    private static String impactView(boolean sufficient, HttpServletRequest request, Model model) {
        if (sufficient) {
            return FORM_VIEW + "::sufficient";
        }
        model.addAttribute("sufficientSrc", request.getRequestURI() + "?" + request.getQueryString() + "&sufficient=true");
        return FORM_VIEW + "::impact";
    }

    private void addEditModel(Model model, CompanyClosureEntry entry, Locale locale) {
        model.addAttribute("companyClosureId", entry.id());
        model.addAttribute("companyClosureName", entry.name(locale));
        model.addAttribute("olderVersions", olderVersionsOf(entry));
        model.addAttribute("summaries", companyClosureApplicationService.summaries(entry.id()));
        // the labels tell planned, current and past versions apart
        final LocalDate today = LocalDate.now(clock);
        model.addAttribute("today", today);
        model.addAttribute("pastValidUntil", pastValidUntil(entry, today));
        model.addAttribute("currentVersion", entry.versionAt(today).orElse(null));
        final Year currentYear = Year.from(today);
        final List<CompanyClosureEntry> entries = List.of(entry);
        final Year to = lastYearOf(entries, currentYear);
        // the form shows the versions only, the excluded persons have a group of their own
        final List<CompanyClosureTimelineYear> timeline = CompanyClosureTimeline.of(entries, currentYear, to, today,
            vacationTypesById(), Map.of(), locale, true);
        model.addAttribute("timeline", timeline);
        final CompanyClosureFormDto form = (CompanyClosureFormDto) model.getAttribute(COMPANY_CLOSURE);
        model.addAttribute("versionIndexByValidFrom", versionIndexByValidFrom(form));
        addFormModel(model, locale, vacationTypesOf(entry));
    }

    /**
     * @return the names of the persons the closures exclude now or did exclude, by id
     */
    private Map<PersonId, String> excludedPersonNames(List<CompanyClosureEntry> entries) {
        final Set<PersonId> personIds = entries.stream()
            .flatMap(entry -> entry.exclusions().stream())
            .map(CompanyClosureExclusion::personId)
            .collect(toSet());
        if (personIds.isEmpty()) {
            return Map.of();
        }
        return personService.getAllPersonsByIds(personIds).stream()
            .collect(toMap(Person::getIdAsPersonId, Person::getNiceName));
    }

    /**
     * The timeline places the versions by the "valid from" they are stored with, the form keeps it while it is changed.
     *
     * @return the index of each version of the form by the "valid from" it is stored with
     */
    private static Map<LocalDate, Integer> versionIndexByValidFrom(CompanyClosureFormDto form) {
        final List<CompanyClosureVersionFormDto> versions = form.getVersions();
        final Map<LocalDate, Integer> indexByValidFrom = new HashMap<>();
        for (int index = 0; index < versions.size(); index++) {
            indexByValidFrom.put(versions.get(index).getOriginalValidFrom(), index);
        }
        return indexByValidFrom;
    }

    /**
     * @return the last day of each version that a later one has replaced by today, by its "valid from"
     */
    private static Map<LocalDate, LocalDate> pastValidUntil(CompanyClosureEntry entry, LocalDate today) {
        final List<LocalDate> validFroms = entry.validFroms();
        final Map<LocalDate, LocalDate> validUntil = new HashMap<>();
        for (int i = 1; i < validFroms.size() && !validFroms.get(i).isAfter(today); i++) {
            validUntil.put(validFroms.get(i - 1), validFroms.get(i).minusDays(1));
        }
        return validUntil;
    }

    /**
     * @return the holiday types and the types the versions store, even if inactive or no longer of category holiday,
     * so a version keeping its type can be saved
     */
    private List<VacationType<?>> vacationTypesOf(CompanyClosureEntry entry) {
        final List<VacationType<?>> types = holidayTypes();
        entry.versions().stream()
            .map(CompanyClosureVersion::vacationTypeId)
            .filter(Objects::nonNull)
            .distinct()
            .filter(id -> types.stream().noneMatch(type -> type.getId().equals(id)))
            .forEach(id -> vacationTypeService.getById(id).ifPresent(types::add));
        return types;
    }

    /**
     * @return the versions starting in the current year or later, which can be changed, the latest first
     */
    private List<CompanyClosureVersionFormDto> editableVersionsOf(CompanyClosureEntry entry) {
        final LocalDate startOfYear = minValidFrom();
        return entry.versions().stream()
            .filter(version -> isEditable(version, startOfYear))
            .sorted(comparing(CompanyClosureVersion::validFrom, reverseOrder()))
            .map(CompanyClosureVersionFormDto::new)
            .toList();
    }

    /**
     * @return the versions starting before the current year, which cannot be changed anymore, the latest first and
     * the initial one last
     */
    private List<CompanyClosureVersion> olderVersionsOf(CompanyClosureEntry entry) {
        final LocalDate startOfYear = minValidFrom();
        return entry.versions().stream()
            .filter(version -> !isEditable(version, startOfYear))
            .sorted(comparing(CompanyClosureVersion::validFrom, nullsLast(reverseOrder())))
            .toList();
    }

    private static boolean isEditable(CompanyClosureVersion version, LocalDate startOfYear) {
        final LocalDate validFrom = version.validFrom();
        return validFrom != null && !validFrom.isBefore(startOfYear);
    }

    private void addFormModel(Model model, Locale locale, List<VacationType<?>> vacationTypes) {
        final CompanyClosureFormDto form = (CompanyClosureFormDto) model.getAttribute(COMPANY_CLOSURE);
        addPersonsToExclude(form, "", model);
        model.addAttribute(MIN_VALID_FROM, minValidFrom());
        model.addAttribute("namePlaceholders", namePlaceholders(locale));
        model.addAttribute("dayLengths", DAY_LENGTHS);
        model.addAttribute("vacationTypes", vacationTypes);
    }

    /**
     * @return the active types of category holiday, the company vacation type first
     */
    private List<VacationType<?>> holidayTypes() {
        return vacationTypeService.getActiveVacationTypes().stream()
            .filter(type -> type.isOfCategory(HOLIDAY))
            .sorted(comparing(type -> !type.isCompanyVacation()))
            // vacationTypesOf adds the types the versions keep
            .collect(toCollection(ArrayList::new));
    }

    /**
     * The hint is addressed to the person maintaining the names, so it is in their language. The name it shows is
     * the one readers of the field's language see, so it is in the field's language, e.g. "Leer: „Company closure“".
     *
     * @return per supported language the hint which name is shown if the name is left empty
     */
    private Map<Locale, String> namePlaceholders(Locale locale) {
        return Arrays.stream(SupportedLanguages.values())
            .map(SupportedLanguages::getLocale)
            .collect(toMap(identity(), language -> namePlaceholder(language, locale)));
    }

    private String namePlaceholder(Locale language, Locale locale) {
        final String defaultName = messageSource.getMessage("absences.overview.company-closure", new Object[]{}, language);
        return messageSource.getMessage("company-closure.data.names.placeholder", new Object[]{defaultName}, locale);
    }

    /**
     * @return one name per supported language: the names given by a user, the translations of a closure provided
     * by the application that has not been renamed
     */
    private static List<CompanyClosureNameFormDto> namesOf(CompanyClosureEntry entry) {
        final Map<Locale, String> nameByLocale = nameByLocaleOf(entry);
        return Arrays.stream(SupportedLanguages.values())
            .map(language -> nameForm(language, nameByLocale))
            .toList();
    }

    private static CompanyClosureNameFormDto nameForm(SupportedLanguages language, Map<Locale, String> nameByLocale) {
        final Locale locale = language.getLocale();
        return new CompanyClosureNameFormDto(locale, nameByLocale.getOrDefault(locale, ""));
    }

    private static CompanyClosureNameFormDto emptyNameForm(SupportedLanguages language) {
        return new CompanyClosureNameFormDto(language.getLocale(), "");
    }

    private static Map<Locale, String> nameByLocaleOf(CompanyClosureEntry entry) {
        if (!entry.names().isEmpty()) {
            return entry.names();
        }
        return Arrays.stream(SupportedLanguages.values())
            .map(SupportedLanguages::getLocale)
            .collect(toMap(identity(), entry::name));
    }

    private LocalDate minValidFrom() {
        return Year.now(clock).atDay(1);
    }

    /**
     * A save that gives a version a type creates its days from 1 January of the current year, every other change acts
     * from today on. A closure without a type before and after the save has no applications.
     */
    private void syncApplications(CompanyClosureEntry before, CompanyClosureEntry after, Person signedInUser) {
        if (hasType(before) || hasType(after)) {
            final LocalDate createFrom = givesAVersionAType(before, after) ? Year.now(clock).atDay(1) : LocalDate.now(clock);
            companyClosureApplicationService.syncEntry(after.id(), signedInUser, createFrom);
        }
    }

    private static boolean hasType(CompanyClosureEntry entry) {
        return entry.versions().stream().map(CompanyClosureVersion::vacationTypeId).anyMatch(Objects::nonNull);
    }

    /**
     * @return whether a version of the closure after the save has a type while the version valid at its start before
     * the save had none: a new version, a type added to a version or a version moved to days without a type
     */
    private static boolean givesAVersionAType(CompanyClosureEntry before, CompanyClosureEntry after) {
        return after.versions().stream()
            .filter(CompanyClosureViewController::isTypedFromADate)
            .anyMatch(version -> before.vacationTypeIdAt(version.validFrom()).isEmpty());
    }

    /**
     * The initial version without a date cannot be changed, only versions from a date on can get a type.
     */
    private static boolean isTypedFromADate(CompanyClosureVersion version) {
        return version.vacationTypeId() != null && version.validFrom() != null;
    }

    private CompanyClosureEntry getEntry(Long id) {
        return companyClosureService.getCompanyClosureEntries().stream()
            .filter(entry -> entry.id().equals(id))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    }
}
