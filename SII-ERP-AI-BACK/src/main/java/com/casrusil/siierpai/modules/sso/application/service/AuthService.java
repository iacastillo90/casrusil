package com.casrusil.siierpai.modules.sso.application.service;

import com.casrusil.siierpai.modules.sso.application.dto.AuthResult;
import com.casrusil.siierpai.modules.sso.domain.model.Company;
import com.casrusil.siierpai.modules.sso.domain.model.User;
import com.casrusil.siierpai.modules.sso.domain.model.UserRole;
import com.casrusil.siierpai.modules.sso.domain.port.out.CompanyRepository;
import com.casrusil.siierpai.modules.sso.domain.port.out.UserRepository;
import com.casrusil.siierpai.modules.sso.infrastructure.security.JwtTokenProvider;
import com.casrusil.siierpai.shared.domain.exception.DomainException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Servicio de aplicación para la autenticación y registro de usuarios.
 * 
 * <p>
 * Maneja el ciclo de vida de la seguridad: registro de nuevas empresas,
 * login de usuarios y generación de tokens JWT.
 * 
 * <h2>Responsabilidades:</h2>
 * <ul>
 * <li>Registrar nuevas empresas y sus usuarios administradores.</li>
 * <li>Autenticar credenciales (email/password).</li>
 * <li>Generar tokens JWT para sesiones stateless.</li>
 * <li>Publicar eventos de creación de empresa (para seeding de datos).</li>
 * </ul>
 * 
 * @see JwtTokenProvider
 * @see CompanyManagementService
 * @since 1.0
 */
@Service
public class AuthService {

    private static final org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(AuthService.class);

    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final com.casrusil.siierpai.modules.sso.domain.port.in.ManageCompanyUseCase companyManagementService;
    private final CompanyMembershipService membershipService;

    public AuthService(CompanyRepository companyRepository, UserRepository userRepository,
            PasswordEncoder passwordEncoder, JwtTokenProvider jwtTokenProvider,
            com.casrusil.siierpai.modules.sso.domain.port.in.ManageCompanyUseCase companyManagementService,
            CompanyMembershipService membershipService) {
        this.companyRepository = companyRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.companyManagementService = companyManagementService;
        this.membershipService = membershipService;
    }

    @Transactional
    public AuthResult registerCompany(String rut, String razonSocial, String adminEmail, String adminPassword) {
        logger.info("Intentando registrar empresa RUT: {}", rut);

        if (userRepository.findByEmail(adminEmail).isPresent()) {
            throw new DomainException("El usuario con email " + adminEmail + " ya existe") {
            };
        }

        // Delegate company creation to CompanyManagementService to ensure consistent
        // logic and event publishing
        Company company = companyManagementService.registerCompany(rut, razonSocial, adminEmail);

        String passwordHash = passwordEncoder.encode(adminPassword);
        User adminUser = User.create(adminEmail, "Administrador", passwordHash, UserRole.ADMIN, company.getId());
        userRepository.save(adminUser);

        logger.info("Empresa y usuario registrados exitosamente. ID Usuario: {}", adminUser.getId().getValue());

        String token = jwtTokenProvider.generateToken(adminUser.getId(), company.getId(), adminUser.getRole());
        return new AuthResult(token, adminUser, company, adminUser.getRole());
    }

    /**
     * Excepción de credenciales inválidas. Mensaje genérico e idéntico tanto si el
     * usuario no existe como si la contraseña es incorrecta, para evitar la
     * enumeración de cuentas (OWASP A07).
     */
    public static class InvalidCredentialsException extends DomainException {
        public InvalidCredentialsException() {
            super("Credenciales inválidas");
        }
    }

    public AuthResult login(String email, String password) {
        logger.debug("Intento de login recibido");

        // SEGURIDAD: mismo resultado ("Credenciales inválidas") si el usuario no
        // existe o si la contraseña no coincide. No se registran emails ni motivos
        // en los logs para no facilitar la enumeración de usuarios.
        User user = userRepository.findByEmail(email)
                .orElseThrow(InvalidCredentialsException::new);

        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }

        if (!user.isActive()) {
            throw new DomainException("El usuario está inactivo") {
            };
        }

        // P6: se entra a la empresa por defecto si su membresía sigue utilizable; si no, a la
        // primera membresía activa de una empresa activa. El rol es el de ESA membresía.
        CompanyMembershipService.ActiveMembership active = membershipService.defaultMembership(user)
                .orElseThrow(() -> new DomainException(
                        "No tienes acceso a ninguna empresa activa. Pide a un administrador que te invite.") {
                });

        logger.info("Login exitoso para el usuario ID: {}", user.getId().getValue());

        return issue(user, active);
    }

    /**
     * Cambia la empresa activa de la sesión (P6). La empresa destino se identifica por la
     * membresía del propio usuario, nunca por un id de empresa enviado por el cliente: una
     * membresía ajena, inactiva o de una empresa inactiva responde 404.
     *
     * @return un JWT nuevo con la empresa y el rol de esa membresía
     */
    public AuthResult switchCompany(com.casrusil.siierpai.shared.domain.valueobject.UserId userId,
            java.util.UUID membershipId) {
        User user = userRepository.findById(userId)
                .filter(User::isActive)
                .orElseThrow(InvalidCredentialsException::new);
        return issue(user, membershipService.requireOwnActiveMembership(userId, membershipId));
    }

    private AuthResult issue(User user, CompanyMembershipService.ActiveMembership active) {
        Company company = active.company();
        UserRole role = active.membership().getRole();
        String token = jwtTokenProvider.generateToken(user.getId(), company.getId(), role);
        return new AuthResult(token, user, company, role);
    }
}
