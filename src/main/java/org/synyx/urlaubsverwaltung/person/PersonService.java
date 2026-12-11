package org.synyx.urlaubsverwaltung.person;

import org.springframework.data.domain.Page;
import org.synyx.urlaubsverwaltung.account.Account;

import java.time.Year;
import java.util.Collection;
import java.util.List;
import java.util.Optional;


/**
 * Service provides access to {@link Person} entities.
 */
public interface PersonService {

    /**
     * Create a new person using the given attributes.
     * <p>
     * Sets default mail notifications and roles
     *
     * @param username  with that the person can sign in
     * @param firstName of the person
     * @param lastName  of the person
     * @param email     address to get mail notifications
     * @return created person
     */
    Person create(String username, String firstName, String lastName, String email);

    /**
     * Create a new person using the given attributes.
     * Sets default mail notifications and roles
     *
     * @param username      with that the person can sign in
     * @param firstName     of the person
     * @param lastName      of the person
     * @param email         address to get mail notifications
     * @param emailVerified whether the identity provider has verified the email address, {@code null} if unknown
     * @return created person
     */
    Person create(String username, String firstName, String lastName, String email, Boolean emailVerified);

    /**
     * Create a new person using the given attributes, generating and setting key pair.
     *
     * @param username      with that the person can sign in
     * @param firstName     of the person
     * @param lastName      of the person
     * @param email         address to get mail notifications
     * @param notifications contains types of mail notifications the person will get
     * @param permissions   contains the roles of the person
     * @return created person
     */
    Person create(String username, String firstName, String lastName, String email,
                  List<MailNotification> notifications, List<Role> permissions);

    /**
     * Updates the given data of the person with the given id. Data that is not part of the given
     * {@linkplain PersonUpdate} stays untouched.
     *
     * @param personId   of the person to update
     * @param personUpdate describing the data to change
     * @return updated person
     * @throws IllegalArgumentException if there is no person with the given id
     */
    Person update(PersonId personId, PersonUpdate personUpdate);

    /**
     * Deletes the person with the given id and everything that belongs to them.
     *
     * @param personId         of the person to delete
     * @param signedInUserId   of the person who wants to delete the given person
     * @throws IllegalArgumentException if there is no person with the given id
     */
    void delete(PersonId personId, PersonId signedInUserId);

    /**
     * finds a {@link Person} in the database by its primary key.
     *
     * @param id Long the id of the person
     * @return optional {@link Person} for the given id
     */
    Optional<Person> getPersonByID(Long id);

    /**
     * finds a {@link Person} in the database by username.
     *
     * @param username of the person
     * @return optional {@link Person} for the given username
     */
    Optional<Person> getPersonByUsername(String username);

    /**
     * finds a {@link Person} in the database by mail address.
     *
     * @param mailAddress of the person
     * @return optional {@link Person} for the given mail address
     */
    Optional<Person> getPersonByMailAddress(String mailAddress);

    /**
     * returns all active persons ordered by first name.
     *
     * @return returns all active persons
     */
    List<Person> getActivePersons();

    /**
     * returns all inactive persons ordered by first name.
     *
     * @return returns all active persons
     */
    List<Person> getInactivePersons();

    /**
     * returns all persons ordered by id.
     *
     * @return returns all persons
     */
    List<Person> getAllPersons();

    /**
     * Finds all persons by their ids ordered by {@link Person#getFirstName()}.
     *
     * @param personIds collection of person ids to find persons for
     * @return ordered list of persons with the given ids, empty list if no persons found
     */
    List<Person> getAllPersonsByIds(Collection<PersonId> personIds);

    /**
     * Returns all persons with an existing {@link Account} in the given year.
     *
     * <p>
     * Having an {@link Account} means that the {@link Person} should have been active at least one day in the given year.
     * An external person is left out of the years in which they did not take part in absence management, see
     * {@link Person#isExternal()}.
     *
     * @param year the year for which to find persons with an account
     * @return list of persons with an account in the specified year
     */
    List<Person> getAllPersonsHavingAccountInYear(Year year);

    /**
     * Find all active persons matching the given pageable.
     *
     * @param pageable page request with sort criteria
     * @return paginated active persons
     */
    default Page<Person> getActivePersons(PersonPageable pageable) {
        return getActivePersons(pageable, "");
    }

    /**
     * Find all active persons matching the given pageable and query.
     *
     * @param pageable page request with sort criteria
     * @param query search query, e.g. firstname and/or lastname
     * @return paginated active persons
     */
    Page<Person> getActivePersons(PersonPageable pageable, String query);

    /**
     * finds all {@link Person}s in the database that have the given {@link Role}.
     *
     * @param role {@link Role}
     * @return {@link List} of {@link Person}
     */
    List<Person> getActivePersonsByRole(Role role);

    /**
     * returns all {@link Person}s that have the given {@link MailNotification} type.
     *
     * @param notification by which the persons are filtered
     * @return list of persons with the given notification type
     */
    List<Person> getActivePersonsWithNotificationType(MailNotification notification);

    /**
     * Find all inactive persons given the pageable.
     *
     * @param pageable page request with sort criteria
     * @return paginated inactive persons
     */
    default Page<Person> getInactivePersons(PersonPageable pageable) {
        return getInactivePersons(pageable, "");
    }

    /**
     * Find all inactive persons matching the given pageable and query.
     *
     * @param pageable page request with sort criteria
     * @param query    search query, e.g. firstname and/or lastname
     * @return paginated inactive persons
     */
    Page<Person> getInactivePersons(PersonPageable pageable, String query);

    /**
     * Returns the external persons, with or without access, whose name contains the given query.
     *
     * @param pageable to request a page
     * @param query    part of the first or last name, an empty query matches every external person
     * @return a page of external persons
     */
    Page<Person> getExternalPersons(PersonPageable pageable, String query);

    /**
     * This method allows to get the signed in user.
     *
     * @return user that is signed in
     */
    Person getSignedInUser();

    /**
     * Adds {@link Role#OFFICE} to the roles of the person with the given id if no
     * other active user with a office role is defined.
     *
     * @param personId of the person that maybe gets the role {@link Role#OFFICE}
     * @return saved {@link Person} with {@link Role#OFFICE} rights
     * if no other active person with {@link Role#OFFICE} is available.
     * @throws IllegalArgumentException if there is no person with the given id
     */
    Person appointAsOfficeUserIfNoOfficeUserPresent(PersonId personId);

    /**
     * Returns the number of all users that have the role USER.
     * These users are called active users.
     *
     * @return number of active users
     */
    int numberOfActivePersons();

    /**
     * Returns the number of persons that have {@link Role#OFFICE} role but exclude the given id from the request
     *
     * @param excludingId without the user with this id
     * @return number of persons with {@link Role#OFFICE} excluding the person with the id
     */
    int numberOfPersonsWithOfficeRoleExcludingPerson(long excludingId);
}
