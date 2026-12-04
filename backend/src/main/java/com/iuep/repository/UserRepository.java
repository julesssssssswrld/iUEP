package com.iuep.repository;

import com.iuep.entity.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByStuId(String stuId);
    Optional<User> findByUsername(String username);
    boolean existsByStuId(String stuId);
    boolean existsByProfilePic(String profilePic);
    boolean existsByUsername(String username);
    Optional<User> findByUsernameAndStuIdNot(String username, String stuId);

    /**
     * Holds the student's row until the transaction ends, so that changes to one student's
     * applications happen one at a time.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.stuId = :stuId")
    Optional<User> lockByStuId(@Param("stuId") String stuId);
}
