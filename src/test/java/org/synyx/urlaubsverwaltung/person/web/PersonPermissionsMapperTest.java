package org.synyx.urlaubsverwaltung.person.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.Role;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.synyx.urlaubsverwaltung.person.web.PersonPermissionsMapper.mapPermissionsDtoToRole;
import static org.synyx.urlaubsverwaltung.person.web.PersonPermissionsMapper.mapRoleToPermissionsDto;
import static org.synyx.urlaubsverwaltung.person.web.PersonPermissionsMapper.mapToPersonPermissionsDto;

class PersonPermissionsMapperTest {

    static Stream<Arguments> personPermissionMapping() {
        return Stream.of(
            arguments(PersonPermissionsRoleDto.USER, List.of(Role.USER)),
            arguments(PersonPermissionsRoleDto.DEPARTMENT_HEAD, List.of(Role.DEPARTMENT_HEAD)),
            arguments(PersonPermissionsRoleDto.SECOND_STAGE_AUTHORITY, List.of(Role.SECOND_STAGE_AUTHORITY)),
            arguments(PersonPermissionsRoleDto.BOSS, List.of(Role.BOSS)),
            arguments(PersonPermissionsRoleDto.OFFICE, List.of(Role.OFFICE)),
            arguments(PersonPermissionsRoleDto.SICK_NOTE_VIEW_ADD_EDIT, List.of(
                Role.SICK_NOTE_VIEW,
                Role.SICK_NOTE_ADD,
                Role.SICK_NOTE_EDIT,
                Role.SICK_NOTE_CANCEL,
                Role.SICK_NOTE_COMMENT
            )),
            arguments(PersonPermissionsRoleDto.APPLICATION_ADD_CANCEL_EDIT, List.of(
                Role.APPLICATION_ADD,
                Role.APPLICATION_EDIT,
                Role.APPLICATION_CANCEL,
                Role.APPLICATION_CANCELLATION_REQUESTED
            )),
            arguments(PersonPermissionsRoleDto.ABSENCE_REPORT_VIEW, List.of(
                Role.APPLICATION_REPORT_VIEW,
                Role.SICK_NOTE_REPORT_VIEW
            ))
        );
    }

    @ParameterizedTest
    @MethodSource("personPermissionMapping")
    void ensurePermissionToRoleMapping(PersonPermissionsRoleDto personPermission, List<Role> expectedRoles) {
        final List<Role> roles = mapPermissionsDtoToRole(List.of(personPermission));
        assertThat(roles).containsAll(expectedRoles);
    }

    @Test
    void ensureInactivePermissionMapsToNoRoles() {
        final List<Role> roles = mapPermissionsDtoToRole(List.of(PersonPermissionsRoleDto.INACTIVE));
        assertThat(roles).isEmpty();
    }

    @Test
    void ensurePermissionsMappingToRolesContainsAllRolesInSortedOrder() {
        final List<PersonPermissionsRoleDto> permissions = Arrays.asList(PersonPermissionsRoleDto.values());
        final List<Role> roles = mapPermissionsDtoToRole(permissions);
        final List<Role> defaultRoles = Arrays.stream(Role.values()).filter(role -> !role.equals(Role.PERSON_ADD)).toList();
        assertThat(roles).containsExactlyElementsOf(defaultRoles);
    }

    static Stream<Arguments> roleMapping() {
        return Stream.of(
            arguments(Role.USER, List.of(PersonPermissionsRoleDto.USER)),
            arguments(Role.DEPARTMENT_HEAD, List.of(PersonPermissionsRoleDto.DEPARTMENT_HEAD)),
            arguments(Role.SECOND_STAGE_AUTHORITY, List.of(PersonPermissionsRoleDto.SECOND_STAGE_AUTHORITY)),
            arguments(Role.BOSS, List.of(PersonPermissionsRoleDto.BOSS)),
            arguments(Role.OFFICE, List.of(PersonPermissionsRoleDto.OFFICE)),
            arguments(Role.SICK_NOTE_VIEW, List.of(PersonPermissionsRoleDto.SICK_NOTE_VIEW_ADD_EDIT)),
            arguments(Role.SICK_NOTE_ADD, List.of(PersonPermissionsRoleDto.SICK_NOTE_VIEW_ADD_EDIT)),
            arguments(Role.SICK_NOTE_EDIT, List.of(PersonPermissionsRoleDto.SICK_NOTE_VIEW_ADD_EDIT)),
            arguments(Role.SICK_NOTE_CANCEL, List.of(PersonPermissionsRoleDto.SICK_NOTE_VIEW_ADD_EDIT)),
            arguments(Role.SICK_NOTE_COMMENT, List.of(PersonPermissionsRoleDto.SICK_NOTE_VIEW_ADD_EDIT)),
            arguments(Role.APPLICATION_ADD, List.of(PersonPermissionsRoleDto.APPLICATION_ADD_CANCEL_EDIT)),
            arguments(Role.APPLICATION_EDIT, List.of(PersonPermissionsRoleDto.APPLICATION_ADD_CANCEL_EDIT)),
            arguments(Role.APPLICATION_CANCEL, List.of(PersonPermissionsRoleDto.APPLICATION_ADD_CANCEL_EDIT)),
            arguments(Role.APPLICATION_CANCELLATION_REQUESTED, List.of(PersonPermissionsRoleDto.APPLICATION_ADD_CANCEL_EDIT)),
            arguments(Role.APPLICATION_REPORT_VIEW, List.of(PersonPermissionsRoleDto.ABSENCE_REPORT_VIEW)),
            arguments(Role.SICK_NOTE_REPORT_VIEW, List.of(PersonPermissionsRoleDto.ABSENCE_REPORT_VIEW))
            );
    }

    @ParameterizedTest
    @MethodSource("roleMapping")
    void ensureRoleToPermissionMapping(Role role, List<PersonPermissionsRoleDto> expectedPermissions) {
        final List<PersonPermissionsRoleDto> roles = mapRoleToPermissionsDto(List.of(role));
        assertThat(roles).containsAll(expectedPermissions);
    }

    @Test
    void ensureRolesMappingToPermissionsContainsAllPermissions() {
        final List<Role> roles = Arrays.asList(Role.values());
        final List<PersonPermissionsRoleDto> permissions = mapRoleToPermissionsDto(roles);
        final List<PersonPermissionsRoleDto> permissionsWithoutInactive = Arrays.stream(PersonPermissionsRoleDto.values())
            .filter(permission -> !permission.equals(PersonPermissionsRoleDto.INACTIVE))
            .toList();
        assertThat(permissions).containsExactlyElementsOf(permissionsWithoutInactive);
    }

    @Test
    void ensurePersonWithoutUserRoleIsMappedToInactivePermission() {
        final Person person = new Person();
        person.setPermissions(List.of());

        final PersonPermissionsDto personPermissionsDto = mapToPersonPermissionsDto(person);
        assertThat(personPermissionsDto.getPermissions()).containsExactly(PersonPermissionsRoleDto.INACTIVE);
        assertThat(personPermissionsDto.getIsInactive()).isTrue();
    }

    @Test
    void ensurePersonWithUserRoleIsNotMappedToInactivePermission() {
        final Person person = new Person();
        person.setPermissions(List.of(Role.USER, Role.OFFICE));

        final PersonPermissionsDto personPermissionsDto = mapToPersonPermissionsDto(person);
        assertThat(personPermissionsDto.getPermissions()).containsExactly(PersonPermissionsRoleDto.USER, PersonPermissionsRoleDto.OFFICE);
        assertThat(personPermissionsDto.getIsInactive()).isFalse();
    }
}
