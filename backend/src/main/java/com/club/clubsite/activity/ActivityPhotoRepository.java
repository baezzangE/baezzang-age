package com.club.clubsite.activity;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ActivityPhotoRepository extends JpaRepository<ActivityPhoto, UUID> {}
