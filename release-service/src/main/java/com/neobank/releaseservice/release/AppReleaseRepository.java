package com.neobank.releaseservice.release;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.UUID;

public interface AppReleaseRepository extends JpaRepository<AppRelease, UUID> {

    List<AppRelease> findAllByOrderByVersionCodeDesc();

    Optional<AppRelease> findFirstByStatusAndChannelInOrderByVersionCodeDesc(ReleaseStatus status,
                                                                             Collection<ReleaseChannel> channels);

    boolean existsByStatusAndChannelInAndMandatoryTrueAndVersionCodeGreaterThan(ReleaseStatus status,
                                                                                Collection<ReleaseChannel> channels,
                                                                                long versionCode);

    /** Plus grand versionCode jamais envoyé (révoqués compris : un numéro ne se réutilise pas). */
    @Query("select max(r.versionCode) from AppRelease r")
    Long findMaxVersionCode();
}
