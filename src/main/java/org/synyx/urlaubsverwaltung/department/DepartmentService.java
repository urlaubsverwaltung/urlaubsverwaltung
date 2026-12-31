package org.synyx.urlaubsverwaltung.department;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonPageable;

import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static java.util.stream.Collectors.toUnmodifiableSet;
import static org.synyx.urlaubsverwaltung.person.Role.BOSS;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;

/**
 * Service for handling {@link Department}s.
 */
public interface DepartmentService {

    /**
     * Check if a {@link Department} with the given departmentId exists or not.
     *
     * @param departmentId id of a {@link Department} to check
     * @return <code>true</code> if the departmentId exists, <code>false</code> otherwise
     */
    boolean departmentExists(Long departmentId);

    /**
     * Returns a department by its unique identifier
     *
     * @param departmentId the unique identifier to of a department
     * @return department to given id
     */
    Optional<Department> getDepartmentById(Long departmentId);

    /**
     * Returns a department by its name
     *
     * @param departmentName the name of a department
     * @return department to given name
     */
    Optional<Department> getDepartmentByName(String departmentName);

    /**
     * adds the given department to repository.
     *
     * @param department the {@link Department} to create
     */
    Department create(Department department);

    /**
     * Updates a given department in repository.
     *
     * @param department the {@link Department} to update
     */
    Department update(Department department);

    /**
     * Deletes department with given id.
     *
     * @param departmentId the unique identifier to delete a department
     */
    void delete(Long departmentId);

    /**
     * @return all departments ordered by the department name
     */
    List<Department> getAllDepartments();

    /**
     * Finds all departments the given person is member of.
     *
     * @param member to get the departments of
     * @return list of departments the given person is assigned to ordered by the department name
     */
    List<Department> getAssignedDepartmentsOfMember(Person member);

    /**
     * Finds all departments the given person is set as department head.
     *
     * @param departmentHead to get the departments of
     * @return list of departments the department head manages ordered by {@link Department#getName()}.
     */
    List<Department> getManagedDepartmentsOfDepartmentHead(Person departmentHead);

    /**
     * Finds all departments the given person is set as second stage authority.
     *
     * @param secondStageAuthority to get the departments of
     * @return list of departments the second stage authority manages ordered by {@link Department#getName()}.
     */
    List<Department> getManagedDepartmentsOfSecondStageAuthority(Person secondStageAuthority);

    /**
     * Finds all departments the given person has access to see the data
     * <p>
     * If the person has the permission:
     * <ul>
     * <li>BOSS or OFFICE - return all departments</li>
     * <li>DEPARTMENT_HEAD - return all managed department of the person as department head</li>
     * <li>SECOND_STAGE_AUTHORITY - return all managed department of the person as second stage authority</li>
     * </ul>
     * </p>
     *
     * @param person to check the permissions
     * @return List of departments which are accessible by the given person
     */
    List<Department> getDepartmentsPersonHasAccessTo(Person person);

    /**
     * Get all active (waiting or allowed) applications for leave of the members of the departments of the given person
     * for the provided period. Sorted by the start date of the application.
     *
     * @param member    to get the departments of
     * @param startDate of the period
     * @param endDate   of the period
     * @return list of waiting or allowed applications for leave of departments members
     */
    List<Application> getApplicationsFromColleaguesOf(Person member, LocalDate startDate, LocalDate endDate);

    /**
     * Get all distinct members of the departments (including the given person and second stage authorities)
     * where the given person is department head.
     *
     * @param departmentHead consider all departments of this department head
     * @return empty list when given person is not a {@link org.synyx.urlaubsverwaltung.person.Role#DEPARTMENT_HEAD},
     * otherwise all unique members of the department head departments.
     */
    List<Person> getMembersForDepartmentHead(Person departmentHead);

    /**
     * Get all distinct members of the departments (including the given person)
     * where the given person is second stage authority.
     *
     * @param secondStageAuthority consider all departments of this second stage authority
     * @return empty list when given person is not a {@link org.synyx.urlaubsverwaltung.person.Role#SECOND_STAGE_AUTHORITY},
     * otherwise all unique members of the second stage authority departments.
     */
    List<Person> getMembersForSecondStageAuthority(Person secondStageAuthority);

    /**
     * Check if the given department head manages a department that the given person is assigned to.
     *
     * @param departmentHead to be checked if he is the department head of a department that the given person is
     *                       assigned to
     * @param person         to be checked if he is assigned to a department that has the given department head
     * @return {@code true} if the given department head manages a department that the given person is assigned to,
     * else {@code false}
     */
    boolean isDepartmentHeadAllowedToManagePerson(Person departmentHead, Person person);

    /**
     * Batch variant of {@link #isDepartmentHeadAllowedToManagePerson(Person, Person)}: returns the subset of the given
     * department heads that manage a department the given person is a member of.
     * <p>
     * The memberships of all given department heads and the person are loaded with a single query instead of one query
     * per department head.
     *
     * @param departmentHeads to be checked (typically the active persons with role {@code DEPARTMENT_HEAD})
     * @param person          to be checked if managed by the department heads
     * @return the given department heads that are allowed to manage the given person, preserving the input order
     */
    List<Person> getDepartmentHeadsAllowedToManagePerson(List<Person> departmentHeads, Person person);

    /**
     * Check the role of the given person and return a {@link List} of all managed {@link Person}s.
     * Managed members are all persons for which a privileged person are responsible
     * for and can perform actions for this person.
     *
     * <p>
     * Members must have been added to the department in or before the given year.
     * (Requesting members for 2024 will not return members that were added in 2025.)
     *
     * <p>
     * Both sides of the relationship must also still exist. A member who was part of the department during the given
     * year but has left it since is not returned, and a department head or second stage authority who has handed a
     * department over gets none of its members - not even for the years in which they led it. A membership that has
     * ended is history and grants nothing.
     *
     * @param person person to get managed members for
     * @param year   to restrict the result set
     * @return empty list when person has no authority to manage other person, otherwise all managed members for the person
     */
    List<Person> getManagedMembersOfPerson(Person person, Year year);

    /**
     * Check the role of the given person and return a {@link Page} of all managed and active {@link Person}s for the
     * {@link Pageable} request. Managed members are all persons for which a privileged person are responsible
     * for and can perform actions for this person.
     *
     * @param person         person to get managed members for
     * @param personPageable person pageable
     * @param query          query firstname, lastname
     * @return all managed and active members for the person
     */
    Page<Person> getManagedActiveMembersOfPerson(Person person, PersonPageable personPageable, String query);

    /**
     * Check the role of the given person and return a {@link List} of all managed and active {@link Person}s.
     * Managed members are all persons for which a privileged person are responsible
     * for and can perform actions for this person.
     *
     * @param person person to get managed members for
     * @return all managed and active members for the person
     */
    List<Person> getManagedActiveMembersOfPerson(Person person);

    /**
     * Check the role of the given person and return a {@link Page} of all managed and active {@link Person}s for the
     * {@link Pageable} request. Managed members are all persons for which a privileged person are responsible
     * for and can perform actions for this person.
     *
     * @param person         person to get managed members for
     * @param personPageable person pageable
     * @param query          query firstname, lastname
     * @return all managed and inactive members for the person
     */
    Page<Person> getManagedInactiveMembersOfPerson(Person person, PersonPageable personPageable, String query);

    /**
     * Check the role of the given person and return a {@link Page} of all managed and active {@link Person}s for the
     * {@link Pageable} request. Managed members are all persons for which a privileged person are responsible
     * for and can perform actions for this person.
     *
     * @param person         person to get managed members for
     * @param departmentId   departmentId to get managed members for
     * @param personPageable person pageable
     * @param query          query for firstname, lastname
     * @return all managed and active members for the person
     */
    Page<Person> getManagedActiveMembersOfPersonAndDepartment(Person person, Long departmentId, PersonPageable personPageable, String query);

    /**
     * Check the role of the given person and return a {@link Page} of all managed and inactive {@link Person}s for the
     * {@link Pageable} request. Managed members are all persons for which a privileged person are responsible
     * for and can perform actions for this person.
     *
     * @param person         person to get managed members for
     * @param departmentId   departmentId to get managed members for
     * @param personPageable person pageable
     * @param query          query for firstname, lastname
     * @return all managed and inactive members for the person
     */
    Page<Person> getManagedInactiveMembersOfPersonAndDepartment(Person person, Long departmentId, PersonPageable personPageable, String query);

    /**
     * Returns all active persons that are currently not member of any department.
     * A second stage authority who is not member of a department is part of the result, too.
     *
     * @param personPageable to define the page and the sorting
     * @param query          to filter the persons by their name, ignoring case
     * @return page of active persons without department
     */
    Page<Person> getActivePersonsWithoutDepartment(PersonPageable personPageable, String query);

    /**
     * Get all distinct managed members of the department head.
     * Managed members are all persons for which the department head are responsible for and can
     * perform actions for this person.
     *
     * @param departmentHead to know all the members of the department
     * @return empty list when given person is not a {@link org.synyx.urlaubsverwaltung.person.Role#DEPARTMENT_HEAD},
     * otherwise all managed members.
     */
    List<Person> getManagedMembersOfDepartmentHead(Person departmentHead);

    /**
     * Check if the given secondStageAuthority is responsible for the department that the given person is assigned to.
     *
     * @param secondStageAuthority to be checked if he is responsible for a department that the given person is
     *                             assigned to
     * @param person               to be checked if he is assigned to a department that has the given secondStageAuthority
     * @return {@code true} if the given secondStageAuthority is responsible for a department that the given person is
     * assigned to, else {@code false}
     */
    boolean isSecondStageAuthorityAllowedToManagePerson(Person secondStageAuthority, Person person);

    /**
     * Batch variant of {@link #isSecondStageAuthorityAllowedToManagePerson(Person, Person)}: returns the subset of the
     * given second stage authorities that are responsible for a department the given person is a member of.
     * <p>
     * The memberships of all given second stage authorities and the person are loaded with a single query instead of
     * one query per second stage authority.
     *
     * @param secondStageAuthorities to be checked (typically the active persons with role {@code SECOND_STAGE_AUTHORITY})
     * @param person                 to be checked if managed by the second stage authorities
     * @return the given second stage authorities that are allowed to manage the given person, preserving the input order
     */
    List<Person> getSecondStageAuthoritiesAllowedToManagePerson(List<Person> secondStageAuthorities, Person person);

    /**
     * The given persons that are a second stage authority of the given department head, i.e. decide about the department
     * head. A department head does not see the sick notes and the overtime of their own approver. Unless the department
     * head manages them as second stage authority as well.
     *
     * @param departmentHead whose approvers are looked for
     * @param persons        to be checked, typically the members the department head manages
     * @return empty list when the given person is not a {@link org.synyx.urlaubsverwaltung.person.Role#DEPARTMENT_HEAD},
     * otherwise the own approvers among the given persons
     */
    List<Person> getOwnApproversOfDepartmentHead(Person departmentHead, List<Person> persons);

    /**
     * Get all distinct managed members of the second stage authority.
     * Managed members are all persons for which the second stage authority are responsible for and can
     * perform actions for this person.
     *
     * @param secondStageAuthority to know all the members of the department
     * @return all managed members of the second stage authority
     */
    List<Person> getManagedMembersForSecondStageAuthority(Person secondStageAuthority);

    /**
     * Check if the given signed in user is allowed to access the data of the given person.
     *
     * @param signedInUser to check the permissions
     * @param person       which data should be accessed
     * @return {@code true} if the given user may access the data of the given person, else {@code false}
     */
    boolean isSignedInUserAllowedToAccessPersonData(Person signedInUser, Person person);

    /**
     * Same rule as {@link #isSignedInUserAllowedToAccessPersonData(Person, Person)}, answered from memberships that
     * were read once for the request - asking the service would read them again for every checked person.
     *
     * @param membersAsDepartmentHead       {@link #getMembersForDepartmentHead(Person)} of the signed in user, empty if not a department head
     * @param membersAsSecondStageAuthority {@link #getMembersForSecondStageAuthority(Person)} of the signed in user, empty if not a second stage authority
     */
    static Predicate<Person> allowedToAccessPersonData(Person signedInUser, List<Person> membersAsDepartmentHead, List<Person> membersAsSecondStageAuthority) {

        if (signedInUser.hasRole(OFFICE) || signedInUser.hasRole(BOSS)) {
            return person -> true;
        }

        final Set<Person> managedPersons = Stream.of(membersAsDepartmentHead, membersAsSecondStageAuthority)
            .flatMap(List::stream)
            .collect(toUnmodifiableSet());

        return person -> signedInUser.equals(person) || managedPersons.contains(person);
    }

    /**
     * Check if the given {@link Person} is allowed to access the data of the {@link Department}.
     *
     * @param person     to check the permissions
     * @param department which data should be accessed
     * @return {@code true} if the given user may access the data of the given person, else {@code false}
     */
    boolean isPersonAllowedToManageDepartment(Person person, Department department);

    /**
     * Returns the number of departments
     *
     * @return number of departments
     */
    long getNumberOfDepartments();

    /**
     * Get all department names for the given persons as a map. The list of department names is sorted.
     *
     * @param persons to get the department names for
     * @return a map of personId mapped to sorted department names
     */
    Map<PersonId, List<String>> getDepartmentNamesByMembers(List<Person> persons);

    /**
     * Get the ids of the departments the given persons are currently members of (department head and second stage
     * authority memberships are not taken into account), with a single lookup for all persons.
     *
     * @param persons to get the department ids for
     * @return a map of personId mapped to the ids of the departments the person is a member of
     */
    Map<PersonId, Set<Long>> getDepartmentIdsByMembers(List<Person> persons);

    /**
     * Checks whether two persons are in the same department or not or one person of both is
     * {@linkplain org.synyx.urlaubsverwaltung.person.Role#DEPARTMENT_HEAD} or {@linkplain org.synyx.urlaubsverwaltung.person.Role#SECOND_STAGE_AUTHORITY}
     * of the other person.
     *
     * @param person      a person
     * @param otherPerson another person
     * @return {@code true} when the persons have a department match, {@code false} otherwise
     */
    boolean hasDepartmentMatch(Person person, Person otherPerson);
}
