package hu.ettermifoglalas;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface OpeningHoursRepository extends JpaRepository<OpeningHours, Long> {
    Optional<OpeningHours> findByDayOfWeekIgnoreCase(String dayOfWeek);
}