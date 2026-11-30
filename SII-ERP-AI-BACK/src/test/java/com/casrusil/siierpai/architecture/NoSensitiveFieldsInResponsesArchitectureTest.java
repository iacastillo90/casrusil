package com.casrusil.siierpai.architecture;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.BeanPropertyDefinition;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regla C6: ninguna respuesta de un controller puede serializar campos sensibles
 * (hash o texto de contraseñas, contraseñas o contenido de certificados, llaves
 * privadas, secretos ni tokens de invitación/SII).
 *
 * <p>
 * Recorre el tipo de retorno de cada handler (desenvolviendo ResponseEntity,
 * colecciones, Optional, Map y arreglos) y le pregunta a Jackson qué propiedades
 * va a escribir, así que respeta {@code @JsonIgnore}. Cualquier propiedad con un
 * nombre sensible hace fallar el test.
 * </p>
 */
class NoSensitiveFieldsInResponsesArchitectureTest {

    private static final String BASE_PACKAGE = "com.casrusil";
    private static final Pattern SENSITIVE = Pattern.compile(
            "^(passwordhash|password|passwd|hashedpassword|certificatedata|certpassword|privatekey|rsask"
                    + "|secret|secretkey|apikey|clientsecret|token|accesstoken|refreshtoken|invitationtoken)$");

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    void ningunaRespuestaSerializaCamposSensibles() throws Exception {
        List<String> violations = new ArrayList<>();
        List<Class<?>> controllers = controllers();
        assertFalse(controllers.isEmpty(), "El escaneo no encontró controllers; revisa el paquete base");

        for (Class<?> controller : controllers) {
            for (Method method : controller.getDeclaredMethods()) {
                if (!AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)) {
                    continue;
                }
                JavaType type = mapper.getTypeFactory().constructType(method.getGenericReturnType());
                String where = controller.getSimpleName() + "#" + method.getName();
                inspect(type, where, new HashSet<>(), violations);
            }
        }

        assertTrue(violations.isEmpty(), "Respuestas con campos sensibles:\n" + String.join("\n", violations));
    }

    @Test
    void laReglaDetectaLaEntidadUserSiSeDevolvieraSinDto() {
        // Control del propio test: la entidad tiene passwordHash, pero con @JsonIgnore
        // Jackson no lo escribe; un tipo con el campo visible sí debe detectarse.
        List<String> violations = new ArrayList<>();
        inspect(mapper.constructType(Exposed.class), "control", new HashSet<>(), violations);
        assertFalse(violations.isEmpty(), "La regla no detectó un passwordHash visible");

        List<String> none = new ArrayList<>();
        inspect(mapper.constructType(com.casrusil.siierpai.modules.sso.domain.model.User.class), "control",
                new HashSet<>(), none);
        assertTrue(none.isEmpty(), "La entidad User expone: " + none);
    }

    private void inspect(JavaType type, String path, Set<Class<?>> seen, List<String> violations) {
        if (type == null) {
            return;
        }
        if (type.isContainerType() || type.isReferenceType()) {
            inspect(type.getContentType(), path, seen, violations);
            if (type.isMapLikeType()) {
                inspect(type.getKeyType(), path, seen, violations);
            }
            return;
        }
        for (int i = 0; i < type.containedTypeCount(); i++) {
            inspect(type.containedType(i), path, seen, violations); // ResponseEntity<T>, Page<T>, ...
        }
        Class<?> raw = type.getRawClass();
        if (!raw.getName().startsWith(BASE_PACKAGE) || raw.isEnum() || !seen.add(raw)) {
            return;
        }
        for (BeanPropertyDefinition property : mapper.getSerializationConfig().introspect(type).findProperties()) {
            if (!property.couldSerialize()) {
                continue;
            }
            String name = property.getName();
            if (SENSITIVE.matcher(name.toLowerCase(Locale.ROOT).replace("_", "")).matches()) {
                violations.add(path + " -> " + raw.getSimpleName() + "." + name);
            }
            inspect(property.getPrimaryType(), path + " -> " + raw.getSimpleName() + "." + name, seen, violations);
        }
    }

    private static List<Class<?>> controllers() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        List<Class<?>> result = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(BASE_PACKAGE)) {
            result.add(Class.forName(definition.getBeanClassName()));
        }
        return result;
    }

    /** Tipo de control con el hash visible. */
    @SuppressWarnings("unused")
    static final class Exposed {
        public String getEmail() {
            return "a@b.c";
        }

        public String getPasswordHash() {
            return "$2a$10$x";
        }
    }
}
