package org.synyx.urlaubsverwaltung.person.web;

import de.focus_shift.launchpad.api.HasLaunchpad;
import org.springframework.boot.data.autoconfigure.web.DataWebProperties;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonPageRequest;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.search.HasPersonSearch;
import org.synyx.urlaubsverwaltung.search.PersonSearchUiFragmentSupplier;
import org.synyx.urlaubsverwaltung.search.PersonSuggestionUrlStrategy;
import org.synyx.urlaubsverwaltung.web.html.PaginationDto;

import static org.synyx.urlaubsverwaltung.security.SecurityRules.IS_BOSS_OR_OFFICE;
import static org.synyx.urlaubsverwaltung.web.html.PaginationPageLinkBuilder.buildPageLinkPrefix;

/**
 * Lists the external persons, see {@link Person#isExternal()}. They appear in no other list of persons.
 */
@Controller
@RequestMapping("/web")
public class PersonsExternalViewController implements HasLaunchpad, HasPersonSearch {

    private final PersonService personService;
    private final DataWebProperties dataWebProperties;
    private final PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier;

    PersonsExternalViewController(PersonService personService, DataWebProperties dataWebProperties,
                                  PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier) {
        this.personService = personService;
        this.dataWebProperties = dataWebProperties;
        this.personSearchUiFragmentSupplier = personSearchUiFragmentSupplier;
    }

    @Override
    public PersonSuggestionUrlStrategy personSuggestionUrlStrategy() {
        return (suggestion, context) -> "/web/person/%s".formatted(suggestion.getId());
    }

    @Override
    public PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier() {
        return personSearchUiFragmentSupplier;
    }

    @PreAuthorize(IS_BOSS_OR_OFFICE)
    @GetMapping("/person/external")
    public String showExternalPersons(Pageable pageable, Model model) {

        final PersonPageRequest pageRequest = PersonPageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("firstName", "lastName"));
        final Page<ExternalPersonDto> persons = personService.getExternalPersons(pageRequest, "").map(ExternalPersonDto::of);

        model.addAttribute("personsPagination", new PaginationDto<>(persons, buildPageLinkPrefix(pageable), dataWebProperties.getPageable()));

        return "person/persons_external";
    }

    record ExternalPersonDto(Long id, String niceName, String initials, String gravatarUrl, String email, boolean inactive) {
        static ExternalPersonDto of(Person person) {
            return new ExternalPersonDto(person.getId(), person.getNiceName(), person.getInitials(), person.getGravatarURL(), person.getEmail(), person.isInactive());
        }
    }
}
