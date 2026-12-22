package org.synyx.urlaubsverwaltung.mail;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

interface MailOutboxRepository extends CrudRepository<MailOutboxEntity, Long> {

    @Query("select m.id from mail_outbox m where m.sendAfter <= :now order by m.id")
    List<Long> findDueIds(@Param("now") Instant now, Limit limit);

    @EntityGraph(attributePaths = "attachments")
    List<MailOutboxEntity> findByIdInOrderByIdAsc(Collection<Long> ids);

    @Transactional
    @Modifying
    @Query("update mail_outbox m set m.sendAfter = :sendAfter where m.id in :ids")
    void reschedule(@Param("ids") Collection<Long> ids, @Param("sendAfter") Instant sendAfter);

    @Transactional
    @Modifying
    @Query("update mail_outbox m set m.sendAfter = :sendAfter, m.firstFailedAt = coalesce(m.firstFailedAt, :failedAt) where m.id in :ids")
    void rescheduleFailed(@Param("ids") Collection<Long> ids, @Param("failedAt") Instant failedAt, @Param("sendAfter") Instant sendAfter);

    @Transactional
    @Modifying
    @Query("delete from mail_outbox m where m.id in :ids")
    void deleteAllWithIds(@Param("ids") Collection<Long> ids);
}
