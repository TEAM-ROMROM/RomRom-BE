package com.romrom.member.repository.mongo;

import com.romrom.member.entity.mongo.LocationUsageRecord;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface LocationUsageRecordRepository extends MongoRepository<LocationUsageRecord, String> {
}
