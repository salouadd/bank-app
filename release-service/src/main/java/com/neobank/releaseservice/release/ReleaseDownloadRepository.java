package com.neobank.releaseservice.release;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReleaseDownloadRepository extends JpaRepository<ReleaseDownload, Long> {

    /** [releaseId, nombre] pour chaque version téléchargée au moins une fois. */
    @Query("select d.releaseId, count(d) from ReleaseDownload d group by d.releaseId")
    List<Object[]> countByRelease();
}
