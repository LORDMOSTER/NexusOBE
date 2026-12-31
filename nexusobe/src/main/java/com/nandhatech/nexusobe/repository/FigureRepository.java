package com.nandhatech.nexusobe.repository;

import com.nandhatech.nexusobe.model.Figure;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FigureRepository extends JpaRepository<Figure, Long> {

    List<Figure> findByCourseIdAndStatusNotOrderByUpdatedAtDesc(String courseId, String excludedStatus);

    List<Figure> findByCourseIdAndStatusOrderByUpdatedAtDesc(String courseId, String status);

    Optional<Figure> findFirstByCourseIdAndSha256AndStatusNot(String courseId, String sha256, String excludedStatus);

    Optional<Figure> findFirstByCourseIdAndSignatureAndStatusNot(String courseId, String signature, String excludedStatus);

    List<Figure> findByCourseIdAndGeneratedTrueAndStatusNotOrderByCreatedAtDesc(String courseId, String excludedStatus);
}
