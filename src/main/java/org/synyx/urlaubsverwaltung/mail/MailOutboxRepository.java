package org.synyx.urlaubsverwaltung.mail;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

interface MailOutboxRepository extends CrudRepository<MailOutboxEntity, Long> {

    @Query("select m.id from mail_outbox m where m.sendAfter <= :now order by m.id")
    List<Long> findDueIds(@Param("now") Instant now, Limit limit);
}
