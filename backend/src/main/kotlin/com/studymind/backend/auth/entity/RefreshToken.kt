
package com.studymind.backend.auth.entity

import com.studymind.backend.user.entity.User
import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "refresh_tokens",

    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_refresh_tokens_token_hash",
            columnNames = ["token_hash"]
        )
    ],

    indexes = [
        Index(
            name = "idx_refresh_tokens_user_id",
            columnList = "user_id"
        ),
        Index(
            name = "idx_refresh_tokens_expires_at",
            columnList = "expires_at"
        )
    ],

    check = [
        CheckConstraint(
            name = "ck_refresh_tokens_expiration",
            constraint = "expires_at > created_at"
        ),
        CheckConstraint(
            name = "ck_refresh_tokens_revocation",
            constraint = """
                revoked_at IS NULL
                OR revoked_at >= created_at
            """
        )
    ]
)
class RefreshToken(

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(
        name = "id",
        nullable = false,
        updatable = false
    )
    var id: UUID? = null,

    @ManyToOne(
        fetch = FetchType.LAZY,
        optional = false
    )
    @JoinColumn(
        name = "user_id",
        nullable = false,
        updatable = false,
        foreignKey = ForeignKey(
            name = "fk_refresh_tokens_user"
        )
    )
    @OnDelete(action = OnDeleteAction.CASCADE)
    var user: User,

    @Column(
        name = "token_hash",
        nullable = false,
        length = 255,
        updatable = false
    )
    var tokenHash: String,

    @Column(
        name = "expires_at",
        nullable = false,
        updatable = false
    )
    var expiresAt: Instant,

    @Column(name = "revoked_at")
    var revokedAt: Instant? = null,

    @CreationTimestamp
    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    var createdAt: Instant? = null
)
