package org.synyx.urlaubsverwaltung.companyclosure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.synyx.urlaubsverwaltung.person.Person;

import java.util.Collection;
import java.util.List;

interface CompanyClosureRepository extends JpaRepository<CompanyClosureEntity, Long> {

    List<CompanyClosureEntity> findByLastModifiedBy(Person lastModifiedBy);

    /**
     * Locks the rows until the end of the transaction, ordered by id so that two transactions cannot deadlock.
     */
    @Query(value = "select id from company_closure where id in :ids order by id for update", nativeQuery = true)
    List<Long> lockByIds(Collection<Long> ids);
}
