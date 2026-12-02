package com.studymind.backend.security.model

import com.studymind.backend.user.entity.User
import com.studymind.backend.user.enums.UserRole
import org.springframework.security.core.GrantedAuthority
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.userdetails.UserDetails
import java.util.UUID

class SecurityUser(
    val id: UUID,
    val email: String,
    private val passwordHash: String,
    val fullName: String,
    val role: UserRole,
    val active: Boolean
) : UserDetails {
    override fun getAuthorities(): Collection<GrantedAuthority> =
        listOf(SimpleGrantedAuthority("ROLE_${role.name}"))

    override fun getPassword(): String = passwordHash

    override fun getUsername(): String = email

    override fun isAccountNonExpired(): Boolean = true

    override fun isAccountNonLocked(): Boolean = true

    override fun isCredentialsNonExpired(): Boolean = true

    override fun isEnabled(): Boolean = active

    override fun toString(): String =
        "SecurityUser(id=$id, email='$email', role=$role, active=$active)"

    companion object {
        fun from(user: User): SecurityUser {
            val userId = requireNotNull(user.id) { "Persisted User must have a non-null id" }
            return SecurityUser(
                id = userId,
                email = user.email,
                passwordHash = user.passwordHash,
                fullName = user.fullName,
                role = user.role,
                active = user.isActive
            )
        }
    }
}
