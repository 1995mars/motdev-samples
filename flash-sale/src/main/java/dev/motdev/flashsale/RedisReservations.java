package dev.motdev.flashsale;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

/**
 * Fast gate in front of the database. A reservation is a promise to let one user try to pay;
 * it is NOT an order. The order is still decided by {@link ConditionalCheckout}.
 * All keys of a product share the {p:ID} hash tag so the scripts also run on Redis Cluster.
 */
@Service
public class RedisReservations {

    public enum Result { RESERVED, SOLD_OUT, ALREADY_HOLDING }

    // KEYS[1] stock, KEYS[2] holds (sorted set: user -> expiry millis). ARGV[1] user, ARGV[2] expiry.
    private static final DefaultRedisScript<Long> RESERVE = new DefaultRedisScript<>("""
            if redis.call('ZSCORE', KEYS[2], ARGV[1]) then return 2 end
            local stock = tonumber(redis.call('GET', KEYS[1]) or '0')
            if stock <= 0 then return 0 end
            redis.call('DECR', KEYS[1])
            redis.call('ZADD', KEYS[2], ARGV[2], ARGV[1])
            return 1
            """, Long.class);

    // Return expired holds to stock. ARGV[1] now, ARGV[2] batch size: keep each call short.
    private static final DefaultRedisScript<Long> RELEASE_EXPIRED = new DefaultRedisScript<>("""
            local expired = redis.call('ZRANGEBYSCORE', KEYS[2], '-inf', ARGV[1], 'LIMIT', 0, tonumber(ARGV[2]))
            for _, user in ipairs(expired) do
              redis.call('ZREM', KEYS[2], user)
              redis.call('INCR', KEYS[1])
            end
            return #expired
            """, Long.class);

    // Payment went through: the hold is finished and the unit stays sold.
    private static final DefaultRedisScript<Long> COMPLETE = new DefaultRedisScript<>("""
            return redis.call('ZREM', KEYS[2], ARGV[1])
            """, Long.class);

    private final StringRedisTemplate redis;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public RedisReservations(StringRedisTemplate redis) {
        this(redis, Clock.systemUTC());
    }

    RedisReservations(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    public void open(long productId, int stock) {
        redis.delete(keys(productId));
        redis.opsForValue().set(stockKey(productId), Integer.toString(stock));
    }

    public Result reserve(long productId, long userId, Duration holdFor) {
        long expiresAt = clock.millis() + holdFor.toMillis();
        long code = redis.execute(RESERVE, keys(productId), Long.toString(userId), Long.toString(expiresAt));
        return code == 1 ? Result.RESERVED : code == 2 ? Result.ALREADY_HOLDING : Result.SOLD_OUT;
    }

    public void complete(long productId, long userId) {
        redis.execute(COMPLETE, keys(productId), Long.toString(userId));
    }

    public long releaseExpired(long productId, int batchSize) {
        return redis.execute(RELEASE_EXPIRED, keys(productId), Long.toString(clock.millis()), Integer.toString(batchSize));
    }

    public int stock(long productId) {
        String value = redis.opsForValue().get(stockKey(productId));
        return value == null ? 0 : Integer.parseInt(value);
    }

    private static String stockKey(long productId) {
        return "{p:" + productId + "}:stock";
    }

    private static List<String> keys(long productId) {
        return List.of(stockKey(productId), "{p:" + productId + "}:holds");
    }
}
