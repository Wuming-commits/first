package com.example.labrecords.repository;

import com.example.labrecords.domain.Instrument;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InstrumentRepository extends JpaRepository<Instrument, Long> {
  Optional<Instrument> findByCode(String code);
}
