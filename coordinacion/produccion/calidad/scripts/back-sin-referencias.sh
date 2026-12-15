#!/usr/bin/env bash
# Clases de SII-ERP-AI-BACK/src/main cuyo nombre simple no aparece en ningún otro archivo de main
# (candidatos a código muerto). Excluye lo que Spring o JPA usan por anotación sin referencia explícita:
# controladores, @Configuration, @Entity, listeners de eventos, @Scheduled, aspectos, filtros y la clase main.
# Uso: bash back-sin-referencias.sh <ruta a SII-ERP-AI-BACK>
set -euo pipefail
cd "${1:-SII-ERP-AI-BACK}/src/main/java"
find . -name '*.java' | sort | while read -r f; do
  if grep -qE '@(RestController|Controller|Configuration|Entity|Embeddable|EventListener|TransactionalEventListener|Scheduled|Aspect|ControllerAdvice|RestControllerAdvice|SpringBootApplication|ConfigurationProperties|Converter|MappedSuperclass)\b|implements (Filter|HandlerInterceptor|ApplicationListener|ApplicationRunner|CommandLineRunner|HealthIndicator)|extends (OncePerRequestFilter|GenericFilterBean)' "$f"; then continue; fi
  name=$(basename "$f" .java)
  if ! grep -rqw "$name" --include='*.java' --exclude="$name.java" . ; then echo "${f#./}"; fi
done
