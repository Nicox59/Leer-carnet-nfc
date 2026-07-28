# Acceso Cédula NFC

Prototipo Android para leer, con autorización de la persona titular, la
aplicación ICAO eMRTD de una cédula de identidad chilena electrónica.

El flujo replica lo que hacen las aplicaciones lectoras de documentos:

1. La cámara reconoce las tres líneas MRZ del reverso.
2. De la MRZ se obtienen número de documento, nacimiento y vencimiento.
3. Esos valores forman la clave BAC (o permiten intentar PACE).
4. NFC abre un canal seguro con el chip y lee su estructura LDS.
5. La app muestra los datos en memoria y comprueba la integridad disponible.

## Estado actual

- Proyecto Android nativo en Kotlin.
- OCR local con ML Kit para tarjetas TD1 chilenas.
- Ingreso manual si la cámara no reconoce la MRZ.
- Lectura NFC ISO-DEP mediante JMRTD/SCUBA.
- Acceso BAC y prueba de PACE cuando el documento lo anuncia.
- Detección de la versión LDS y grupos presentes.
- Lectura de DG1, DG2, DG7, DG11, DG12, DG13 y DG15 cuando existen.
- Presentación de datos personales y fotografía DG2.
- Compatibilidad de imagen JPEG y JPEG2000.
- Comparación de hashes de los grupos leídos contra EF.SOD.
- Verificación de la firma interna de EF.SOD con el certificado incluido.
- Token HMAC seudónimo generado con una clave no exportable de Android
  Keystore.
- Sin base de datos, sin API, sin permisos de Internet y sin persistencia de
  datos personales.
- Capturas de pantalla y vista en aplicaciones recientes bloqueadas con
  `FLAG_SECURE`.

El APK de demostración queda en:

`app/build/outputs/apk/debug/app-debug.apk`

## Compilar

Requisitos:

- JDK 17.
- Android SDK 35.
- Un teléfono Android 8 o posterior con NFC.

En PowerShell:

```powershell
.\Construir-APK.ps1
```

O directamente, con `JAVA_HOME` apuntando a un JDK 17:

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

## Probar en un teléfono

1. Activa NFC.
2. Instala el APK debug.
3. Abre **Acceso Cédula NFC**.
4. Escanea el reverso o ingresa manualmente los tres campos BAC.
5. Marca la autorización sólo con la persona titular presente.
6. Acerca la cédula a la antena NFC y mantenla inmóvil.

La posición de la antena cambia según el teléfono. La lectura de DG2 suele ser
la parte más lenta.

## Qué significan los grupos observados

- **DG1:** datos MRZ: nombres, nacionalidad, sexo, nacimiento, número y
  vencimiento del documento.
- **DG2:** imagen facial.
- **DG7:** firma o marca mostrada.
- **DG11:** datos personales adicionales.
- **DG12:** datos adicionales del documento y emisión.
- **DG13:** información opcional definida por el emisor.
- **DG15:** clave pública asociada a Active Authentication.
- **EF.SOD:** hashes firmados de los grupos de datos.

La estructura se basa en ICAO Doc 9303, especialmente las partes 5, 10, 11 y
12. La [Resolución Exenta 466 de 2024](https://www.bcn.cl/leychile/navegar?idNorma=1209132)
confirma para la cédula chilena la aplicación ICAO eMRTD y los mecanismos BAC,
EAC, autenticación pasiva y activa.

## Límite de seguridad importante

Este prototipo puede demostrar que:

- el teléfono abrió el chip con BAC/PACE;
- los grupos leídos coinciden con los hashes de EF.SOD;
- EF.SOD fue firmado por el certificado de documento incluido.

Todavía **no** demuestra que ese certificado fue emitido por una autoridad
chilena confiable. Para eso falta cargar y mantener una fuente confiable de
certificados raíz CSCA de Chile y validar la cadena completa, fechas,
revocación y política del emisor. Tampoco se implementó aún la validación del
resultado de Active Authentication/Chip Authentication.

Por esa razón la interfaz muestra «lectura técnica» y no «identidad
verificada».

## Diseño recomendado para acceso al laboratorio

Para estudiantes, conviene que la cédula sea un factor de presencia y no una
nueva base de datos de identidad:

1. Preinscribir el RUN institucional mediante una fuente autorizada.
2. Al ingreso, leer el chip con consentimiento visible.
3. Validar EF.SOD y la cadena CSCA chilena.
4. Derivar en el servidor un identificador HMAC no reversible.
5. Compararlo con la lista habilitada.
6. Guardar sólo token, fecha/hora, laboratorio y resultado.
7. No guardar DG2, MRZ, número de documento ni dirección salvo necesidad
   formal, base jurídica y plazo de eliminación definido.

Para visitantes externos puede ser necesario conservar nombre, responsable de
la visita y motivo, pero debe existir un aviso de privacidad y un plazo corto de
retención.

La Ley 19.628 rige actualmente. La [Ley 21.719](https://www.bcn.cl/leychile/navegar?idNorma=1209272)
entra en vigencia el 1 de diciembre de 2026 y regula expresamente datos
biométricos, consentimiento, seguridad y responsabilidad. Antes de un piloto
real debe revisarse el caso con la unidad jurídica y de protección de datos de
la universidad.

## Privacidad incorporada

- No se declara permiso `INTERNET`.
- `allowBackup=false` y reglas de extracción excluyen los datos de la app.
- Los datos y la foto existen sólo durante la pantalla actual.
- El botón **Borrar la pantalla** elimina las referencias visibles.
- El token local no contiene RUN ni nombre, pero es específico de esa
  instalación; no reemplaza el diseño de tokens del servidor.
- Los mensajes de error no registran datos personales en Logcat.

## Pendiente antes de producción

- Validación CSCA/DSC con una fuente oficial y proceso de actualización.
- Verificación completa de Active Authentication o Chip Authentication.
- Pruebas con muestras autorizadas de cédulas 2013 y 2024, chilenas y de
  extranjeros.
- Política institucional de finalidad, consentimiento, retención, acceso y
  eliminación.
- Backend autenticado, cifrado, auditable y con separación de roles.
- Pruebas de seguridad móvil, NFC, OCR, pérdida de conexión y documentos
  alterados.
- Instalación firmada para distribución interna; el APK actual es debug.
