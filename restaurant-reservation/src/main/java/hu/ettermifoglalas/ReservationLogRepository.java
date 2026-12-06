package hu.ettermifoglalas;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ReservationLogRepository extends JpaRepository<ReservationLog, Long> {
    List<ReservationLog> findAllByOrderByChangedAtDesc();
}