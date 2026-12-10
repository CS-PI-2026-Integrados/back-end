package br.com.sicape.api.domain.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.repository.query.Param;

import br.com.sicape.api.domain.entity.Convicted;
import br.com.sicape.api.domain.entity.JudicialDistrict;
import br.com.sicape.api.domain.enums.ConvictedStatus;
import br.com.sicape.api.domain.valueobject.Cpf;

public interface ConvictedRepository extends BaseRepository<Convicted> {
    long countByDistrict(JudicialDistrict district);

    long countByDistrictAndStatus(JudicialDistrict district, ConvictedStatus status);

    @Query("""
        select count(c) from Convicted c
        where c.district = :district and c.status = :status
          and exists (
            select a.id from Attendance a
            where a.convicted = c and a.district = :district
              and a.createdAt >= :start and a.createdAt < :end
          )
        """)
    long countWithRecentAttendance(
        @Param("district") JudicialDistrict district,
        @Param("status") ConvictedStatus status,
        @Param("start") Instant start,
        @Param("end") Instant end
    );

    @EntityGraph(attributePaths = {"photo", "processes", "processes.process"})
    Optional<Convicted> findByUuidAndDistrict(UUID uuid, JudicialDistrict district);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Convicted c where c.uuid = :uuid and c.district = :district")
    Optional<Convicted> findForUpdate(
        @Param("uuid") UUID uuid,
        @Param("district") JudicialDistrict district
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Convicted c where c.uuid = :uuid and c.district = :district and c.status = :status")
    Optional<Convicted> findForAttendance(
        @Param("uuid") UUID uuid,
        @Param("district") JudicialDistrict district,
        @Param("status") ConvictedStatus status
    );

    boolean existsByCpfAndDistrict(Cpf cpf, JudicialDistrict district);

    boolean existsByCpfAndDistrictAndUuidNot(Cpf cpf, JudicialDistrict district, UUID uuid);

    List<Convicted> findAllByUuidInAndDistrict(
        Collection<UUID> uuids,
        JudicialDistrict district
    );

    @EntityGraph(attributePaths = {"photo", "processes", "processes.process"})
    Optional<Convicted> findByUuidAndDistrictAndStatusNot(
        UUID uuid,
        JudicialDistrict district,
        ConvictedStatus status
    );

    @Query(
        value = """
            select distinct convicted from Convicted convicted
            left join convicted.processes link
            left join link.process process
            where convicted.district = :district
              and (:status is null or convicted.status = :status)
              and (
                :search = ''
                or lower(convicted.name) like concat('%', :search, '%')
                or (:digits <> '' and convicted.cpf.value like concat('%', :digits, '%'))
                or (:digits <> '' and process.normalizedNumber like concat('%', :digits, '%'))
                or lower(process.number) like concat('%', :search, '%')
              )
            """,
        countQuery = """
            select count(distinct convicted.id) from Convicted convicted
            left join convicted.processes link
            left join link.process process
            where convicted.district = :district
              and (:status is null or convicted.status = :status)
              and (
                :search = ''
                or lower(convicted.name) like concat('%', :search, '%')
                or (:digits is not null and convicted.cpf.value like concat('%', :digits, '%'))
                or (:digits is not null and process.normalizedNumber like concat('%', :digits, '%'))
                or lower(process.number) like concat('%', :search, '%')
              )
            """
    )
    Page<Convicted> search(
        @Param("district") JudicialDistrict district,
        @Param("status") ConvictedStatus status,
        @Param("search") String search,
        @Param("digits") String digits,
        Pageable pageable
    );

    @Query("""
        select new br.com.sicape.api.domain.repository.ProcessConvictedCount(process.uuid, count(distinct convicted.id))
        from Convicted convicted
        join convicted.processes link
        join link.process process
        where process.uuid in :processUuids
          and convicted.district = :district
          and convicted.status = :status
        group by process.uuid
        """)
    List<ProcessConvictedCount> countActiveByProcesses(
        @Param("processUuids") Collection<UUID> processUuids,
        @Param("district") JudicialDistrict district,
        @Param("status") ConvictedStatus status
    );

    @Query("""
      select new br.com.sicape.api.domain.repository.ProcessConvictedName(
        process.uuid, convicted.name
      )
      from Convicted convicted
      join convicted.processes link
      join link.process process
      where process.uuid in :processUuids
        and convicted.district = :district
        and convicted.status = :status
      order by convicted.name asc
      """)
    List<ProcessConvictedName> findActiveNamesByProcesses(
      @Param("processUuids") Collection<UUID> processUuids,
      @Param("district") JudicialDistrict district,
      @Param("status") ConvictedStatus status
    );
}
