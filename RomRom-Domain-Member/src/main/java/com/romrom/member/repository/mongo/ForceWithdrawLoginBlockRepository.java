package com.romrom.member.repository.mongo;

import com.romrom.member.entity.mongo.ForceWithdrawLoginBlock;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface ForceWithdrawLoginBlockRepository extends MongoRepository<ForceWithdrawLoginBlock, String> {
}
