package org.synyx.urlaubsverwaltung.person.extension;

import de.focus_shift.urlaubsverwaltung.extension.api.person.MailNotificationDTO;
import de.focus_shift.urlaubsverwaltung.extension.api.person.PersonDTO;
import de.focus_shift.urlaubsverwaltung.extension.api.person.RoleDTO;
import org.synyx.urlaubsverwaltung.person.MailNotification;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonUpdate;
import org.synyx.urlaubsverwaltung.person.Role;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.lang.Boolean.FALSE;
import static java.util.function.Function.identity;
import static java.util.function.Predicate.not;

final class PersonDTOMapper {

    /**
     * Extensions only know the roles of the extension API, which may lag behind {@link Role}.
     */
    private static final Set<String> ROLES_KNOWN_TO_EXTENSIONS = Arrays.stream(RoleDTO.values())
        .map(Enum::name)
        .collect(Collectors.toSet());

    private PersonDTOMapper() {
        // Utility classes should not have public constructors java:S1118
    }

    /**
     * @param keptPermissions permissions of the person that extensions do not know and therefore cannot send back,
     *                        see {@link #permissionsUnknownToExtensions(Person)}. They are kept unless the person is
     *                        deactivated.
     */
    static PersonUpdate toPersonUpdate(PersonDTO personDTO, Set<Role> keptPermissions) {
        return PersonUpdate
            .ofPersonalData(personDTO.username(), personDTO.firstName(), personDTO.lastName(), personDTO.email())
            .withPermissions(toRoles(personDTO, keptPermissions))
            .withNotifications(toMailNotifications(personDTO));
    }

    static PersonDTO toPersonDTO(Person person) {
        return PersonDTO.builder()
            .id(person.getId())
            .username(person.getUsername())
            .lastName(person.getLastName())
            .firstName(person.getFirstName())
            .email(person.getEmail())
            .enabled(person.isActive())
            .permissions(toRoleDTOs(person))
            .notifications(toMailNotificationDTOs(person))
            .build();
    }

    private static Set<MailNotification> toMailNotifications(PersonDTO personDTO) {
        return personDTO.notifications().stream().map(dto -> MailNotification.valueOf(dto.name())).collect(Collectors.toSet());
    }

    private static Set<MailNotificationDTO> toMailNotificationDTOs(Person person) {
        return person.getNotifications().stream().map(domain -> MailNotificationDTO.valueOf(domain.name())).collect(Collectors.toSet());
    }

    static Set<Role> permissionsUnknownToExtensions(Person person) {
        return person.getPermissions().stream()
            .filter(not(PersonDTOMapper::isKnownToExtensions))
            .collect(Collectors.toSet());
    }

    private static Set<Role> toRoles(PersonDTO personDTO, Set<Role> keptPermissions) {
        if (FALSE.equals(personDTO.enabled())) {
            return Set.of();
        }
        return Stream.of(
                personDTO.permissions().stream().map(roleDTO -> Role.valueOf(roleDTO.name())),
                Stream.of(Role.USER),
                keptPermissions.stream()
            )
            .flatMap(identity())
            .collect(Collectors.toSet());
    }

    private static Set<RoleDTO> toRoleDTOs(Person person) {
        return person.getPermissions()
            .stream()
            .filter(PersonDTOMapper::isKnownToExtensions)
            .map(role -> RoleDTO.valueOf(role.name()))
            .collect(Collectors.toSet());
    }

    private static boolean isKnownToExtensions(Role role) {
        return ROLES_KNOWN_TO_EXTENSIONS.contains(role.name());
    }
}
