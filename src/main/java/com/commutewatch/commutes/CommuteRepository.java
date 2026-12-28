package com.commutewatch.commutes;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface CommuteRepository extends JpaRepository<Commute, UUID> {
    @Query("""
            select c from Commute c where c.active and c.scheduleEnabled and c.owner.status = ACTIVE
            and c.id > :after order by c.id
            """)
    java.util.List<Commute> candidates(UUID after, Pageable page);
    Optional<Commute> findByIdAndOwner_Id(UUID id, UUID owner);
    Page<Commute> findByOwner_Id(UUID owner, Pageable page);
    Page<Commute> findByOwner_IdAndActive(UUID owner, boolean active, Pageable page);
}
