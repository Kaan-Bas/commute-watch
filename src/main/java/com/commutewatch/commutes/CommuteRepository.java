package com.commutewatch.commutes;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

interface CommuteRepository extends JpaRepository<Commute, UUID> {
    Optional<Commute> findByIdAndOwner_Id(UUID id, UUID owner);
    Page<Commute> findByOwner_Id(UUID owner, Pageable page);
    Page<Commute> findByOwner_IdAndActive(UUID owner, boolean active, Pageable page);
}
