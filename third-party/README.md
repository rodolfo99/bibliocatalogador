# Dependencias redistribuidas

El servidor incluye MARC4J 2.9.6 sin modificaciones. Se conserva como biblioteca
separada `BOOT-INF/lib/marc4j-2.9.6.jar` dentro del JAR ejecutable Spring Boot.
El archivo `marc4j-2.9.6-sources.jar` contiene su código fuente correspondiente;
`LGPL-2.1.txt` contiene su licencia. El código de MARC4J conserva sus avisos de autoría.

Se permite modificar y sustituir esta biblioteca, así como analizar y depurar
la combinación para realizar esas modificaciones, conforme a su licencia.
Para sustituirla: compile su versión de MARC4J, instálela en su repositorio Maven,
actualice la dependencia `org.marc4j:marc4j` en `backend/catalog/pom.xml` y
reconstruya con `mvn -f backend/pom.xml package -DskipTests`.
No se necesita un servicio propietario para reconstruir el servidor.

Fuente original: [MARC4J](https://github.com/marc4j/marc4j).
Las demás dependencias conservan sus licencias dentro de los JAR y de los
archivos `3rdpartylicenses.txt` de Angular. Véase también `../NOTICE.md`.
