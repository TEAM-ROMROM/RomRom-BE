package com.romrom.member.repository.mongo;

import com.romrom.member.entity.mongo.WithdrawnMemberAccessLog;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface WithdrawnMemberAccessLogRepository extends MongoRepository<WithdrawnMemberAccessLog, String> {
}
