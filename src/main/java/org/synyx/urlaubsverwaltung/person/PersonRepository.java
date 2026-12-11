package org.synyx.urlaubsverwaltung.person;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Repository for {@link Person} entities.
 */
interface PersonRepository extends JpaRepository<Person, Long> {

    @Modifying
    void deleteById(Long id);

    Optional<Person> findByUsernameIgnoreCase(String username);

    Optional<Person> findByEmailIgnoreCase(String email);

    int countByPermissionsContainingAndExternalFalse(Role permission);

    int countByPermissionsContainingAndIdNotIn(Role permission, List<Long> id);

    List<Person> findByPermissionsNotContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(Role permission);

    @Query("select p from Person p where :permission not member of p.permissions and p.external = false and cast(strpos(lower(concat(p.firstName,' ',p.lastName)), lower(:query)) AS INTEGER) > 0")
    Page<Person> findByPermissionsNotContainingAndByNiceNameContainingIgnoreCase(@Param("permission") Role role, @Param("query") String query, Pageable pageable);

    List<Person> findByPermissionsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(Role permission);

    @Query("select p from Person p where :permission member of p.permissions and p.external = false and cast(strpos(lower(concat(p.firstName,' ',p.lastName)), lower(:query)) AS INTEGER) > 0")
    Page<Person> findByPermissionsContainingAndNiceNameContainingIgnoreCase(@Param("permission") Role permission, @Param("query") String nameQuery, Pageable pageable);

    List<Person> findByPermissionsContainingAndPermissionsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(Role permission, Role otherPermission);

    List<Person> findByPermissionsContainingAndNotificationsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(Role permission, MailNotification mailNotification);

    @Query("select p from Person p where p.external = true and cast(strpos(lower(concat(p.firstName,' ',p.lastName)), lower(:query)) AS INTEGER) > 0")
    Page<Person> findByExternalTrueAndNiceNameContainingIgnoreCase(@Param("query") String nameQuery, Pageable pageable);

    List<Person> findAllByOrderByIdAsc();

    @Query("SELECT DISTINCT p FROM Person p " +
        "JOIN account a ON p.id = a.person.id " +
        "AND a.validFrom <= make_date(:year, 12, 31) " +
        "AND a.validTo >= make_date(:year, 1, 1) " +
        "WHERE p.external = false " +
        "OR EXISTS (SELECT ap FROM person_active_period ap WHERE ap.personId = p.id " +
        "AND ap.validFrom < :yearEnd AND (ap.validTo IS NULL OR ap.validTo > :yearStart))")
    List<Person> findAllWithAccountByYear(int year, Instant yearStart, Instant yearEnd);

    List<Person> findAllByIdIsInOrderByFirstNameAscLastNameAsc(Collection<Long> personIds);
}
