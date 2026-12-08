# Diagramas de arquitectura y seguridad · LabAccess

Estado documentado: rama `main` (`1851e52`, con fichaje QR, cola offline cifrada en SQLCipher y traspaso tras `401`) junto al backend del grupo (`servidor.py`: el común de la asignatura con las dos rutas del fichaje), alineado con [Documento_de_Diseno_Seguridad.md](./Documento_de_Diseno_Seguridad.md).

---

## 1. Modelo de dominio

Entidades conceptuales del sistema de control de accesos a sala crítica y sus relaciones.

```mermaid
classDiagram
    direction TB

    class TerminalDeGarita {
        +keystore : AES-256-GCM
        +biometria : CryptoObject
        +bdLocal : SQLCipher labaccess.db
        +camara : CameraX y ZXing offline
    }

    class Sesion {
        +token : String Bearer
        +estado : SinSesion | PendienteDeGuardar | Bloqueada | Abierta
        +claveBD : ByteArray 256 bits
        +traspaso401 : List~FichajePendiente~ en RAM
    }

    class Vigilante {
        +usuario : String
        +nombre : String
        +rol : usuario | admin
        +correo : String solo servidor
        +dni : String solo servidor
    }

    class FichajePendiente {
        +id : Long
        +vigilante : String
        +codigo : String formato E000101
        +hora_local : String declarada
    }

    class Fichaje {
        +id : Int
        +tipo : ENTRADA | SALIDA
        +hora_recepcion : String servidor
        +hora_local : String opcional
        +diferido : Boolean
        +vigilante : String del token
    }

    class RegistroDeAcceso {
        +id : Int
        +persona : String
        +detalle : String
        +fecha : String
        +vigilante : String
    }

    class CredencialQR {
        +uri : appsegura://credencial/E000101
        +tipo : Estatica tarjeta fisica
        +secreto : Ninguno sin firma
    }

    class Empleado {
        +codigo : String formato E000101
        +nombre : String
        +departamento : String
        +autorizado : Boolean
        +dentro : Boolean
    }

    class SalaCritica {
        +controlPaso : Presencia fisica
        +cerraduraConectada : Ninguna
        +clavesApertura : Ninguna
    }

    Vigilante "1" --> "0..1" Sesion : inicia
    Sesion "0..1" --> "1" TerminalDeGarita : cifra en
    TerminalDeGarita "1" --> "0..*" FichajePendiente : guarda sin red
    Sesion "1" --> "0..*" Fichaje : autentica Bearer
    Vigilante "1" --> "0..*" RegistroDeAcceso : consulta y confirma
    FichajePendiente ..> Fichaje : sincroniza al volver red
    Fichaje "1" --> "1" RegistroDeAcceso : genera
    Fichaje "0..*" --> "1" Empleado : registra paso de
    CredencialQR "1" --> "1" Empleado : referencia
    Empleado "0..*" --> "1" SalaCritica : entra o sale
    RegistroDeAcceso "0..*" --> "1" SalaCritica : audita
```

---

## 2. Modelo de datos

Esquemas actuales en el terminal (reposo cifrado en Keystore + `sesion.xml` + Room v2 sobre SQLCipher) y en el backend (`servidor.py` en memoria), más el contrato JSON intermedio en `Modelo.kt`.

```mermaid
erDiagram
    ANDROID_KEYSTORE {
        string alias PK "labaccess_clave_datos"
        string algoritmo "AES-256-GCM"
        boolean requiere_huella "true (invalida si nueva huella)"
    }

    SESION_XML {
        string datos "nonce_b64:cifrado_b64"
        string token_ram "Bearer (solo RAM)"
        string usuario_ram "vigilante activo (solo RAM)"
        bytes clave_bd_ram "32B SecureRandom (solo RAM)"
    }

    REGISTROS_ACCESO {
        int id PK
        string persona
        string detalle
        string fecha
        string vigilante "filtro aislamiento local"
    }

    FICHAJES_PENDIENTES {
        long id PK "autoincremental"
        string vigilante "filtro aislamiento local"
        string codigo "E[0-9]{6}"
        string hora_local "declarada por terminal"
    }

    USUARIOS_BACKEND {
        string usuario PK "ana, luis, admin"
        string clave "en claro (riesgo 6 · Bloque IV)"
        string nombre
        string correo "solo servidor (sin UI)"
        string dni "solo servidor (sin UI)"
        string rol "usuario | admin"
    }

    SESIONES_BACKEND {
        string token PK "base64(usuario:ts) · sin TTL"
        string usuario FK
    }

    EMPLEADOS_BACKEND {
        string codigo PK "E000101..E000103"
        string nombre
        string departamento
        boolean autorizado
        boolean dentro
    }

    ELEMENTOS_BACKEND {
        int id PK
        string usuario FK
        string titulo "mapeado a persona"
        string contenido "mapeado a detalle"
        string fecha "YYYY-MM-DD HH:MM"
    }

    FICHAJES_BACKEND {
        int id PK
        string codigo FK
        string nombre
        string tipo "ENTRADA | SALIDA"
        string vigilante FK "derivado del token"
        string hora_recepcion "hora oficial servidor"
        string hora_local "opcional (diferido)"
        boolean diferido
    }

    ANDROID_KEYSTORE ||--|| SESION_XML : "cifra AES-GCM"
    SESION_XML ||--o{ REGISTROS_ACCESO : "descifra SQLCipher con clave_bd"
    SESION_XML ||--o{ FICHAJES_PENDIENTES : "descifra SQLCipher con clave_bd"
    SESION_XML }o--|| SESIONES_BACKEND : "Authorization Bearer"
    USUARIOS_BACKEND ||--o{ SESIONES_BACKEND : "POST /api/login"
    USUARIOS_BACKEND ||--o{ ELEMENTOS_BACKEND : "GET /api/elementos"
    ELEMENTOS_BACKEND ||--o{ REGISTROS_ACCESO : "cachea local"
    FICHAJES_PENDIENTES }o--o| FICHAJES_BACKEND : "POST /api/fichajes (diferido)"
    EMPLEADOS_BACKEND ||--o{ FICHAJES_BACKEND : "GET /api/empleados/{cod}"
    FICHAJES_BACKEND ||--|| ELEMENTOS_BACKEND : "inserta registro"
```

---

## 3. Modelo de amenazas (DFD, fronteras de confianza y adversarios A1–A7)

```mermaid
flowchart LR
    subgraph EXT["Frontera 1 · Entorno no confiable"]
        QR["Credencial QR<br/>Tarjeta física / foto<br/>A6: QR copiado (R12)"]
        APPEXT["Otra app / QR ajeno<br/>Intent appsegura://detalle/...<br/>A2: Mitigado (§4.4)"]
        FIS["Acceso físico / Relevo<br/>Terminal, adb, relevo<br/>A1: Huella + borrado · R1"]
        ROOT["Root / Reloj alterado<br/>A3: RAM y repkg (R2)<br/>A7: hora_local (R14)"]
    end

    subgraph TERM["Frontera 2 · Terminal / Proceso LabAccess"]
        UI["UI Compose + EntradaExterna<br/>• Regex QR e id positivo (sin deep link QR)<br/>• Confirmación manual del vigilante<br/>• FLAG_SECURE · sin copiar clave · R8<br/>• Resiliencia.kt (firma SHA-256 solo log)"]
        PUERTA["PuertaBiometrica + SesionLocal<br/>• CryptoObject ligado a BiometricPrompt<br/>• Token y claveBD solo en RAM abierta<br/>• 401 -> login (no sirve caché)<br/>• R2: RAM legible por root abierta"]
        STORE[("Keystore + sesion.xml + SQLCipher<br/>• AES-256-GCM + BD cifrada<br/>• allowBackup=false · logs limpios<br/>• Borrado total al salir / nueva huella<br/>• R13/R15: pérdida o reenvío de cola al cerrar")]
        REGLA["Regla crítica de red<br/>SSLException / timeout / 5xx -> nunca encola"]
    end

    subgraph NET["Frontera 3 · Red LAN"]
        HTTPS["HTTPS 10.0.2.2:8080<br/>• Pinning 2xSHA-256<br/>• Sin claro en release<br/>• A4 MITM: Bloqueado"]
    end

    subgraph BACK["Frontera 4 · Backend (servidor.py)"]
        APIQR["Fichaje QR (nuevo)<br/>• Valida ^E[0-9]{6}$<br/>• Vigilante del token<br/>• Hora del servidor<br/>• Comprueba autorizado<br/>• Marca diferido"]
        BRECHAS["Brechas heredadas (A5 · Bloque IV)<br/>• IDOR /api/elementos/{id}<br/>• Sin RBAC en /api/admin/*<br/>• Claves sin hash ni sal<br/>• Token predecible y sin TTL<br/>• Enum. /api/empleados/{cod} sin rate limit"]
    end

    QR --> UI
    APPEXT --> UI
    FIS -. "robo / relevo" .-> STORE
    ROOT -. "inspección / reloj" .-> PUERTA
    UI --> PUERTA
    PUERTA --> STORE
    PUERTA --> REGLA
    PUERTA <== "HTTPS + Bearer" ==> HTTPS
    HTTPS <== "HTTPS" ==> APIQR
    HTTPS -. "endpoints heredados" .-> BRECHAS

    classDef ok fill:#123524,stroke:#2ea043,color:#e6edf3
    classDef warn fill:#3b2d0c,stroke:#d29922,color:#e6edf3
    classDef bad fill:#3d1419,stroke:#f85149,color:#e6edf3
    classDef info fill:#132a44,stroke:#58a6ff,color:#e6edf3

    class APPEXT,UI,HTTPS,APIQR ok
    class QR,FIS,REGLA warn
    class ROOT,BRECHAS bad
    class PUERTA,STORE info
```

### Resumen de adversarios (§1.3 y §5 del documento de diseño)

| Adversario | Vector principal | Estado actual |
|---|---|---|
| **A1. Acceso físico / relevo / `adb`** | Robo del terminal, copia de archivos o cambio de turno | **Mitigado en reposo** (Keystore + huella + SQLCipher + borrado total; R1 si comparten huella) |
| **A2. Otra app / QR malicioso** | Deep links manipulados o QR con payload ajeno | **Mitigado** (`EntradaExterna`, regex estricta, sin deep link para QR) |
| **A3. Dispositivo rooteado / reempaquetado** | Lectura de RAM abierta o parcheo del APK para quitar pinning | **Abierto / Detectivo** (R2 y R8; `Resiliencia.kt` solo registra log) |
| **A4. Atacante en red (MITM)** | Proxy o sniffing en LAN | **Mitigado en release** (HTTPS + pinning 2×SHA-256 + `cleartext=false`) |
| **A5. Vigilante curioso contra backend** | IDOR `/elementos/{id}`, `/admin/*` sin RBAC, enumeración `/empleados/{cod}` | **Abierto en el backend** (R6 · Bloque IV) |
| **A6. Empleado con QR copiado** | Fotografía de tarjeta ajena (QR estático sin firma) | **Mitigado parcialmente** (confirmación visual + `autorizado`; R12) |
| **A7. Manipulación de reloj offline** | Modo avión + cambio de reloj del terminal | **Detectivo** (`hora_recepcion` oficial del servidor + marca `diferido`; R14) |

---

## 4. Diagrama de casos de uso

Flujos funcionales actuales implementados en LabAccess.

```mermaid
flowchart LR
    VIG(("Vigilante"))
    EMP(("Empleado<br/>(presenta QR)"))

    subgraph SYS["Sistema LabAccess"]
        UC1(["UC1. Iniciar sesión<br/>POST /api/login"])
        UC2(["UC2. Proteger / abrir<br/>con huella AES-GCM"])
        UC3(["UC3. Consultar registros<br/>API o caché SQLCipher"])
        UC4(["UC4. Sincronizar cola<br/>envía pendientes"])
        UC5(["UC5. Ver detalle<br/>lista o deep link detalle/{id}"])
        UC6(["UC6. Escanear QR<br/>CameraX + ZXing + regex"])
        UC7(["UC7. Consultar empleado<br/>GET /api/empleados/{cod}"])
        UC8(["UC8. Confirmar fichaje<br/>ENTRADA / SALIDA manual"])
        UC9(["UC9. Encolar sin red<br/>guarda en SQLCipher"])
        UC10(["UC10. Reentrar tras 401<br/>traspasa cola al mismo vig."])
        UC11(["UC11. Cerrar sesión<br/>avisa pendientes y borra BD"])
    end

    BIO["«sistema»<br/>Biometría / Keystore"]
    API["«sistema»<br/>Backend HTTPS:8080"]

    VIG --- UC1
    VIG --- UC3
    VIG --- UC5
    VIG --- UC6
    VIG --- UC8
    VIG --- UC11
    EMP -. "muestra tarjeta" .- UC6

    UC1 -. "«include»" .-> UC2
    UC3 -. "«include»" .-> UC4
    UC6 -. "«include»" .-> UC7
    UC9 -. "«extend» (sin red)" .-> UC8
    UC10 -. "«extend» (401)" .-> UC8

    UC2 --- BIO
    UC4 --- API
    UC7 --- API
    UC8 --- API
    UC1 --- API

    classDef core fill:#132a44,stroke:#58a6ff,color:#e6edf3
    classDef qr fill:#123524,stroke:#2ea043,color:#e6edf3
    classDef off fill:#3b2d0c,stroke:#d29922,color:#e6edf3

    class UC1,UC2,UC3,UC5,UC11 core
    class UC6,UC7,UC8 qr
    class UC4,UC9,UC10 off
```

---

## 5. Diagrama de casos de desuso (Misuse Cases)

Relación entre los casos de uso funcionales amenazados, los casos de desuso (ataques) y los controles implementados o pendientes.

```mermaid
flowchart LR
    subgraph UC["Casos de uso amenazados"]
        U1(["Guardar sesión<br/>y caché local"])
        U2(["Login y fichaje<br/>contra la API"])
        U3(["Escanear QR y<br/>abrir detalle"])
        U4(["Confirmar<br/>fichaje QR"])
        U5(["Encolar fichaje<br/>sin conexión"])
        U6(["Consultar API<br/>con Bearer"])
        U7(["Ejecutar APK<br/>en terminal"])
    end

    subgraph MU["Casos de desuso (ataques)"]
        M1(["MU1. Leer token o BD<br/>A1: relevo, robo o adb"])
        M2(["MU2. Interceptar red<br/>A4: proxy MITM / sniffing"])
        M3(["MU3. Inyectar QR o Intent<br/>A2: URL ajena, ../, id inválido"])
        M4(["MU4. Suplantar con foto<br/>A6: copiar QR estático"])
        M5(["MU5. Falsear hora_local<br/>A7: modo avión + reloj"])
        M6(["MU6. IDOR / Enumerar<br/>A5: /elementos, /empleados"])
        M7(["MU7. Reempaquetar / RAM<br/>A3: quitar pinning o root"])
    end

    subgraph CTRL["Controles y mitigaciones"]
        C1["Keystore + SQLCipher<br/>Huella + borrado total<br/>Mitigado en reposo"]
        C2["HTTPS + Pinning SHA-256<br/>Sin claro · SSL no encola<br/>Mitigado en release"]
        C3["EntradaExterna + rutas<br/>Regex estricta · sin deep link QR<br/>Mitigado (§4.4)"]
        C4["Confirmación + autorizado<br/>Vigilante verifica identidad<br/>Parcial · Riesgo 12"]
        C5["hora_recepcion + diferido<br/>Hora oficial del servidor<br/>Detectivo · Riesgo 14"]
        C6["Solo 404 genérico en /api/empleados<br/>Sin RBAC / BOLA / rate-limit<br/>Abierto · Riesgo 6 (Bloque IV)"]
        C7["Resiliencia.kt + R8<br/>Solo log (eludible en 85–91 s)<br/>Detectivo · Riesgos 2 y 8"]
    end

    M1 -. "«threatens»" .-> U1
    M2 -. "«threatens»" .-> U2
    M3 -. "«threatens»" .-> U3
    M4 -. "«threatens»" .-> U4
    M5 -. "«threatens»" .-> U5
    M6 -. "«threatens»" .-> U6
    M7 -. "«threatens»" .-> U7

    C1 -. "«mitigates»" .-> M1
    C2 -. "«mitigates»" .-> M2
    C3 -. "«mitigates»" .-> M3
    C4 -. "«mitigates»" .-> M4
    C5 -. "«mitigates»" .-> M5
    C6 -. "parcial" .-> M6
    C7 -. "«mitigates»" .-> M7

    classDef use fill:#132a44,stroke:#58a6ff,color:#e6edf3
    classDef misuse fill:#3d1419,stroke:#f85149,color:#e6edf3
    classDef ok fill:#123524,stroke:#2ea043,color:#e6edf3
    classDef warn fill:#3b2d0c,stroke:#d29922,color:#e6edf3
    classDef open fill:#3d1419,stroke:#f85149,stroke-dasharray:4 2,color:#e6edf3

    class U1,U2,U3,U4,U5,U6,U7 use
    class M1,M2,M3,M4,M5,M6,M7 misuse
    class C1,C2,C3 ok
    class C4,C5,C7 warn
    class C6 open
```
