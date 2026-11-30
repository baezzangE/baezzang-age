package com.club.clubsite.activity;

import java.util.List;
import org.springframework.data.repository.Repository;

interface ActivityImageRepository extends Repository<ActivityImage, Long> {
    boolean existsByImageUrlIn(List<String> urls);
}
