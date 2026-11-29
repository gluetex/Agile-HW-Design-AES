# 02201 Agile Hardware Design project
# Group 1 - Advanced Encryption Standard

This repository is for the group project in the course [02201 Agile Hardware Design](https://kurser.dtu.dk/course/02201) at the Technical University of Denmark (DTU).

The project is written using the Chisel3 library for Scala, to implement the Advanced Encryption Standard (AES) as defined in the specification published by the National Institute of Standards and Technology (NIST) [^1].
To ensure correctness of the implementation, the validation suite published by NIST [^2], was used as our 'golden model' to compare against, for the different algorithm operating modes that we implemented.

## Introduction / Motivation
Our goal was to see how cryptography standards works when it is built as a hardware. We picked AES because it is the most popular, it is used almost everywhere: in Wi-Fi, in website with HTTPS, and to protect data on disks. What we liked is that the whole algorithm is built from a few simple steps: replacing bytes, moving rows, mixing columns and XOR operations with key. These steps fit well with what hardware is good at.

Instead of building one fixed AES circuit, we wrote a generator in Chisel. You can choose the key size, mode, and the generator builds matching hardware for encryption and decryption.

#### Group Members:
- Timothy Canev (s263982)
- Emre Ertug (s252614)
- Johan Hägg Friis-Hasché (s265287)
- Jakub Koziara (s263983)
- Zbigniew Kruszwic (s263978)

## Features
The key features are outlined below, in no particular order:
- **Configurable key size**: the key size (128, 192 or 256 bits) is a design parameter. The generator builds the right hardware for each size, with 10, 12 or 14 rounds.
- **Encryption core**: encrypts one 128bit block. It does one AES round per clock cycle, so one block takes `Nr + 1` cycles.
- **Decryption core**: by using the inverse steps in reverse order we can get the original data back.
- **Key expansion**: turns the user's key into all round keys at once, so every round key is ready right away.
- **Operating modes**: besides plain single-block encryption (ECB), the project supports CBC, CFB (8bit and 128bit) and OFB modes established by NIST.
- **Ready/valid interface**: every module uses a simple valid/ready handshake, so blocks can be sent one after another without extra waiting.
- **Testing against official data**: our design is tested with unit tests, random tests against software model and Java built-in AES, and official NIST files.
- **Continuous integration**: all tests run automatically on GitHub Actions for every pull request.

## Dependencies
To build the project and run the tests you only need:
- **Java (JDK) 17 or newer**. GitHub Actions uses Temurin 17, and Temurin 21 used locally.
- **sbt**, the Scala build tool. The project uses sbt 2.0.8.



| Library | Version | Used for |
|---|---|---|
| Scala | 2.13.16 | Language |
| Chisel | 6.7.0 | Hardware description |
| ChiselTest | 6.0.0 | Simulation and testing |
| ScalaTest + ScalaCheck (`scalacheck-1-18`) | 3.2.19.0 | Unit tests and random tests |

No separate simulator is needed: ChiselTest uses Treadle a simulator that runs inside JVM.

## Running the project

### Running the tests
Run all tests from the root of the repository:
```
sbt testFull
```
In sbt 2, `sbt test` only runs tests failed on the last run or codes that has changed since, so if the project hasn't changed it will prompt 0 tests were run. `sbt testFull` always runs everything. On GitHub Actions every run starts from a clean copy, so `sbt test` runs everything there.

Run single test file, or the tests in it whose name contains some text:
```
sbt "testOnly AESEncryptSpec"
sbt "testOnly AESCFBSpec -- -z NIST"
```

By default only first records of the NIST Monte Carlo tests is run because it takes a lot of time. In order to run them all, set `AES_FULL_MCT=1` (in PowerShell: `$env:AES_FULL_MCT=1`) before starting sbt:
```
AES_FULL_MCT=1 sbt testFull
```
sbt 2 keeps a server running in the background, and the server keeps the environment it was started with. If it was already running, stop it first with `sbt shutdown`, otherwise the variable is not seen.

The test files are in `src/test/scala`. Each module has its own test file named after it, for example `SubBytesSpec` for `SubBytes`, `AESDecryptSpec` for `AESDecrypt` and `AESCFBSpec` for `AESCFB`. `AESSpec` tests `KeyExpansion` and `AESEncrypt` together, and `AESReference.scala` holds the software models and the reader for the NIST files.

### Generating Verilog
By running the project using `sbt run`, a system verilog file is generated, with the chosen key size and operating mode.

The project is run by
```
sbt run <key size> <operating mode> <frequency> <baud rate>
```
The key size and operating mode are required, and accepted inputs are

Key size:
- 128
- 192
- 256

Operating modes:
- ECB
- CFB
- CBC8
- CBC128
- OFB

The frequency and Baud rate are optional values, that are at standard set to 100MHz and 115200 respectively. These standard values are also used if the input for the frequency and Baud rate are input as less than one.

When using a Basys 3 board, we found that we needed to divide the clock by 4 to get a 25MHz clock. Out input to generate a verilog file for AES-128 operating in ECB mode, suitable for use on the Basys 3 board was thus
```
sbt run 128 ECB 25000000 38400
```

The divide by 4 clock divider was implemented in system verilog, and used as the clock input to the generated system verilog code. The clock divider is not provided here, as its relevance is dependent on the FPGA specifics.

### Running on the FPGA
Using the verilog file, synthesize and implement it on an FPGA of your choice, using a tool such as Vivado. The only input and output required by the generated verilog module, is the `clock` and the 1 bit input/outputs for the UART, `io_txd` and `io_rxd`.

To send data to the FPGA, we have defined the following protocol
| Field | Size | Description |
|---|---:|---|
| Header | 1 byte | Operation type: `0x00` for encryption or `0x01` for decryption. |
| NumberOfStates | 4 bytes | Total number of 128-bit AES states to be transmitted. |
| Key | 16, 24, or 32 bytes | Encryption key. The size is determined by the AES key size configured in the Chisel generator (AES-128, AES-192, or AES-256). |
| IV (optional) | 16 bytes | Initialization Vector used for modes other than ECB. Omitted when using ECB mode. |
| Data | n * 16 bytes | Input data to be encrypted or decrypted, where n is the value specified by `NumberOfStates`. |

## Implementation details
### Overview
![Overview of the AES design](docs/overview.svg)
The cipher goes into `KeyExpansion` module which turns it into all the round keys at once. The data block (128bits) goes into the cipher core. The core keeps the block in a state register and runs it through one AES round per clock cycle, so a full block takes `Nr + 1` cycles.
Same core structure is used for encryption (`AESEncrypt`) and, with the inverse steps, for decryption (`AESDecrypt`). Around the core, a mode wrapper adds the logic for different operational modes.

### AES
AES is a symmetric encryption algorithm. It works on blocks of 128 bits, with three key sizes(128, 192, 256). And key length determine the number of rounds `Nr` will be performed.

| Version | Key length | Rounds (`Nr`) | Round keys |
|---|---|---|---|
| 128-AES | 128 bits | 10 | 11 |
| 192-AES | 192 bits | 12 | 13 |
| 256-AES | 256 bits | 14 | 15 |

Encrypting a block starts with `AddRoundKey` (round 0). Then follow `Nr` rounds of `SubBytes`, `ShiftRows`, `MixColumns` and `AddRoundKey`, where the last round skips `MixColumns`. Every round uses its own round key, so `Nr + 1` round keys are needed, and `KeyExpansion` makes them from the key. Decryption does the same steps backwards, with the inverse of each step.

The parts below follow this order: how a block is stored, the round steps, the key expansion, and then the two cores that put them together.
#### State representation
AES works on a 4x4 grid of bytes called the State. In Chisel this is the `State` bundle: 4 rows of 4 bytes, so every round operation can reach a byte as `rows(r)(c)`.

Outside the cores the data is a plain 128-bit `UInt`. `AESBlock` converts between the two, following FIPS-197 [^1]: byte `n` of the block goes to row `n % 4`, column `n / 4`, so the grid is filled column by column. Byte 0 is the most significant byte, the same order as in the NIST hex strings, and keys use the same order.
#### Round operations
Each AES round is built from four steps. Every step is its own module with a `State` in and a `State` out, and decryption uses the inverse of each step:

| Step | What it does | Inverse |
|---|---|---|
| `SubBytes` | Replaces every byte with its value from the S-box | `InvSubBytes`, uses the inverse S-box |
| `ShiftRows` | Rotates row `r` to the left by `r` bytes. It is only wiring, no logic | `InvShiftRows`, rotates to the right |
| `MixColumns` | Multiplies every column with a fixed matrix in GF(2^8), using only shifts and XOR (`xtime`) | `InvMixColumns`, multiplies with the inverse matrix (14, 11, 13, 9) |
| `AddRoundKey` | XORs the state with the round key | Itself, because XOR undoes itself |

Our inital S-box looked bytes up with `VecInit(table)(index)`. The simulator evaluated this as a long chain of multiplexers, which slowed down the test. Now the 256 values are packed into one 2048-bit constant and a byte is looked up by shifting it (`packed >> (index * 8)`). It gives the same 256 values, but in simulation it's much faster.
#### Key expansion
The `KeyExpansion` module turns the cypher key into `Nr + 1` round keys (11 for 128-AES), following FIPS-197 [^1]. 

The key size (128, 192 or 256 bits) is a parameter, so one generator covers three versions. Wrong sizes are rejected when the hardware is generated.

The module is combinational, so all round keys are ready at once. This makes decryption easier, because it needs keys in reverse. Cost of that is more S-boxes (40 for 128-AES) and little longer logic path.
It's tested with the FIPS-197 examples and with random keys against software model.
#### Encryption core
`AESEncrypt` encrypts one 128-bit block, following the Cipher in FIPS-197 [^1]. It is iterative: there is one copy of the round logic, and the block goes through it once per clock cycle.

- When a block is accepted (`in.fire`), round 0 is done right away. It is only `AddRoundKey` with the first round key, and the result is stored in the state register.
- In the next `Nr` cycles the state goes through `SubBytes`, `ShiftRows`, `MixColumns` and `AddRoundKey`, one round per cycle, and a round counter picks the round key. The last round skips `MixColumns`, a multiplexer takes the `ShiftRows` output instead.
- After `Nr + 1` cycles (11 for 128-AES) the ciphertext is in the state register and `out.valid` goes high.

The key size only changes the number of rounds (10, 12 or 14), so the same core works for all three key sizes. The round keys come from `KeyExpansion` and have to stay the same while a block is being encrypted.

Core won't take a new block while it is busy. The ciphertext wait on the output until it is taken. Next block can enter the same cycle when the result leaves so there are no empty cycles between blocks. One block every `Nr + 1` cycles, that is around 11.6 bits per cycle for the 128-AES. One round per cycle is a trade off, a fully unrolled design would encrypt one block every cycle but then it would need `Nr` copies of the round logic. It would be faster but also requires more hardware to implement.
#### Decryption core
`AESDecrypt` follows the Inverse Cipher in FIPS-197 [^1]. It has the same structure but every step is inversed and the round keys are used in reverse order.

Round 0 is `AddRoundKey` with the last round key. Following that, one cycle each round does `InvShiftRows`, `InvSubBytes`, `AddRoundKey` and `InvMixColumns`, and the last round skips `InvMixColumns`. Round `r` uses round key `Nr - r`. Because `KeyExpansion` gives all the round keys at once, using them in reverse needs no extra hardware, the core just picks them from the other end.

FIPS-197 also describes an Equivalent Inverse Cipher, which keeps the same order of steps as encryption but needs `InvMixColumns` applied to the round keys. We chose the direct version, so both cores can use the round keys from `KeyExpansion` without changes.

Besides the NIST files, one test connects `KeyExpansion`, `AESEncrypt` and `AESDecrypt` in a row and checks that random blocks come out unchanged for all three key sizes.

### Operating modes

#### ECB
ECB (Electronic Codebook) is AES without a mode around it: every 128-bit block is encrypted on its own with the same key. There is no separate ECB module, the cores are used directly (`AES` is `KeyExpansion` and `AESEncrypt` together).

ECB is simple, but the same plaintext block always gives the same ciphertext block, so patterns in the data stay visible. This is why the other modes chain the blocks together with an IV. In our project ECB is mostly used to test the cores against the NIST ECB files.
#### CBC
CBC (Cipher Block Chaining) [^4] fixes the main problem with ECB by chaining the blocks together. Before a plaintext block is encrypted it is XORed with the ciphertext of the block before it. The first block has nothing before it, so it is XORed with the IV instead:
- Encrypt: `C_j = AES(P_j XOR C_j-1)`
- Decrypt: `P_j = AES^-1(C_j) XOR C_j-1`

where `C_-1 = IV`. This way the same plaintext block gives a different ciphertext depending on what came before it, so patterns are not visible anymore.

Unlike CFB and OFB, decryption in CBC needs the real inverse cipher. That's why `AESCBC` has both an `AESEncrypt` and an `AESDecrypt` core, and they share the same `KeyExpansion`, so the round keys are only made once. The `decrypt` input selects which core gets the block and which output is used. It uses more hardware than the other modes, but there's no way around it for CBC.

The module has two registers for the chaining:
- `lastCipher` holds the newest ciphertext block. When encrypting it is written when the output is taken. When decrypting the ciphertext is the input, so it is written as soon as a block is accepted.
- `chain` holds `C_j-1` for the block that is being decrypted, so it can be XORed onto the output of `AESDecrypt` at the end.

When encrypting, the next block can be accepted in the same cycle as the output is taken. In that cycle `lastCipher` is not updated yet, so the output of `AESEncrypt` is used directly as `C_j-1` instead. Without this the second block would be chained with the old value.

Every block takes `Nr + 1` cycles, like in the cores. When encrypting a block needs the ciphertext of the one before it, so only one block can be worked on at a time. Decryption could in theory be done in parallel, because all ciphertext blocks are already known, but we kept it one block at a time so both directions work the same and the module stays simple.

For testing we used the example from NIST SP 800-38A (F.2.1 and F.2.2), random messages of 1 to 8 blocks compared with `AES/CBC/NoPadding` from `javax.crypto` for all three key sizes, and the NIST AESAVS files. Every random message starts with a new IV, so this also tests that the `first` flag works. There are also timing tests that check the `Nr + 1` cycles and that the chaining is still correct when the output is held for a while before it's taken.
#### CFB
CFB (Cipher Feedback) [^4] turns AES into a stream cipher. `AESCFB` keeps a 128-bit input block `I`, which starts as the IV. For every segment of `s` bits:
1. `O = AES(I)`
2. output = input XOR the top `s` bits of `O`
3. the ciphertext segment `C` is shifted into `I` from the right: `I = (I << s) | C`

The segment size is a parameter: `AESCFB(keySize, 128)` is CFB128 (a whole block per step) and `AESCFB(keySize, 8)` is CFB8 (one byte per step). NIST validates three variants (CFB1, CFB8 and CFB128) [^2], and we implemented CFB8 and CFB128.

Encryption and decryption only differ in which side is the ciphertext, so both directions use AES encryption and the module does not need the decryption core. The `decrypt` input only selects which value is fed back into `I`.

Every segment needs the ciphertext of the one before, so only one segment is worked on at a time. A segment takes `Nr + 1` cycles, and the next one can be taken in the same cycle the output is taken. For CFB8 this means one full AES encryption per byte, so it is 16 times slower than CFB128. Like in CBC and OFB, `key`, `iv` and `decrypt` are inputs, and a `first` flag on a segment starts a new message from the IV.
#### OFB
OFB (Output Feedback) [^4] also makes AES work like a stream cipher. We encrypt the IV, then encrypt the result again, and keep doing that for every block. This gives us the keystream. Each data block is XORed with one keystream block:
- `O_j = AES(O_j-1)`, where `O_-1 = IV`
- Encrypt: `C_j = P_j XOR O_j`
- Decrypt: `P_j = C_j XOR O_j`

The keystream only comes from the key and the IV, not from the data. So encrypting and decrypting are the same thing. That's why `AESOFB` has no `decrypt` input and only uses the encryption core.

The module has two registers:
- `keystream` holds the block that goes into AES next. At the start of a message it is the IV, after that it is the last AES output.
- `data` holds the input block, so it can be XORed with the AES output at the end.

The next block can go in the same cycle the output is taken. In that cycle `keystream` is not updated yet, so the AES output is used directly.

Every block takes `Nr + 1` cycles. The keystream doesn't need the data, so it could be made before the data arrives. We didn't do this, to keep the module simple and the same as the other modes.

For testing we used the example from NIST SP 800-38A (F.4.1), random messages of 1 to 8 blocks compared with `AES/OFB/NoPadding` from `javax.crypto` for all three key sizes, and the NIST AESAVS files. Timing tests check the `Nr + 1` cycles and that the output waits until `out.ready`. The Monte Carlo test is only run for 128-bit keys.
### Interface (ready/valid)
The cores (`AES`, `AESEncrypt`, `AESDecrypt`) and the mode modules all take data in and give data out with a ready/valid handshake. In Chisel this is `Decoupled`. `in` and `out` each have three signals:
- `valid`: the sender has data on `bits`.
- `ready`: the receiver can take it.
- `bits`: the data itself.

A block only moves when `valid` and `ready` are both high in the same cycle. In Chisel this is called `fire`.

The core says `in.ready` when it is not busy and the last result has been taken. It is also ready in the cycle the last result is being taken, so the next block can go in right away. When a block is done, `out.valid` goes high and the result stays on `out.bits` until `out.ready` is high. If nobody takes the result, the core does not take a new block, so no data is lost.

The other inputs, like `key`, `iv` and `decrypt`, are normal inputs and are not part of the handshake. They have to stay the same while a block or a message is being worked on.

The mode modules use the same handshake. Their `in.bits` has the data block and the `first` flag, and `out.bits` is the result. Inside, they mostly pass the handshake on to the core. `AESCBC` sends it to the encryption or the decryption core, depending on `decrypt`.

### UART
The UART implementation is the one provided in Martin Schoeberl's [Chisel book](https://www.imm.dtu.dk/~masca/chisel-book.html).

### Controller
The controller instantiates the correct AES module, depending on the provided key size and operating mode, and connects these to registers storing the received values from the UART. The controller also acts a state machine, interpreting the data received via the UART.

## Testing
All modules tested in simulation with ChiselTest and ScalaTest.

- **Known answers**: the worked examples from FIPS-197 [^1] for the steps, `KeyExpansion` and the cores, and from NIST SP 800-38A [^4] for the modes.
- **Random tests**: ScalaCheck makes random keys, IVs and data, and the hardware output is compared with a software model or with the AES that is built into Java (`javax.crypto`), which is an independent implementation.
- **Timing tests**: they check that a block takes `Nr + 1` cycles, that no new block is taken while the core is busy, and that the output is held until `out.ready`.
- **NIST validation files**: the response files (`.rsp`) of the AESAVS [^2], stored in `src/test/resources/nist`. They are read by `NistVectors` in `AESReference.scala`, so testing a new mode is mostly writing a small driver for it. For every mode (ECB, CBC, CFB8, CFB128 and OFB) we run the GFSbox, KeySbox, VarTxt, VarKey and MMT files for all three key sizes, encrypting and decrypting. That is 2,138 test cases per mode.

The NIST Monte Carlo tests chain 1000 encryptions per record, so a single wrong bit anywhere changes the result. They are slow in simulation, so by default only the first records are run (5 for ECB, 1 for the modes). Setting the environment variable `AES_FULL_MCT=1` runs all 100.

All tests run on GitHub Actions with `sbt test`. The whole suite takes about 20 minutes, mostly because the simulator calculates every signal again in every clock cycle, also `KeyExpansion`, even when the key does not change.

## Results
From our extensive test suite, we know that the encryption and decryption works as detailed in the relevant specifications. By testing on an FPGA, we also know that we are able to send data back and forth to do the encryption on the FPGA. While the need to divide the clock is not ideal, we are overall satisfied with the project.

### Resource usage
Using the Vivado synthesis tool we obtained the following number of Look Up Tables used for each generated file:
|  | ECB | CBC | CFB8 | CFB128 | OFB |
|---|---:|---:|---:|---:|---:|
| AES-128 | 5475 | 5865 | 4068 | 4224 | 4223 |
| AES-192 | 5306 | 5836 | 3952 | 4108 | 4107 |
| AES-256 | 6103 | 6623 | 4699 | 4857 | 4854 |

## Agile development process
We built the design step by step. First, we made each AES operation separately, like ShiftRows, SubBytes, MixColumns, AddRoundKey and their inverse versions. We also tested each module on its own to make sure everything worked correctly. After that, we connected all the modules to create the full encryption and decryption cores. In the end, we added the different operating modes one by one.

We use GitHub CI to run all tests every time someone pushes new code or creates a pull request. This helps us find problems quickly. Bigger features, like key expansion and OFB mode, were made on seperate branches and merged later when they were ready.

Instead of writing fixed hardware, we created generators with different parameters. This allowed us to use the same code for all AES versions and test different configurations more easily. We also made the simulation faster, by putting the S-box into one constant, the tests became around 400 times faster.

## Use of AI/LLM tools
Generative AI tools (Claude Code, ChatGPT) were used as a coding assistant and technical advisor, for example to explain parts of AES specification and suggest Chisel constructs. LLMs were used to assist in writing this README. All AI generated suggestions and text were reviewed and verified first by the group members.

## Remaining uncertainties and future work
The clock division could be implemented in Chisel, to allow for a specification of the provided clock, and required clock or clock division. This would allow for all of the functionality to be generated. But for the purposes of this project we found it easier to write the clockdivider by hand.

## Sources
[^1]: National Institute of Standards and Technology (NIST). Advanced Encryption Standard (AES). [DOI](https://doi.org/https://doi.org/10.6028/NIST.FIPS.197-upd1)
[^2]: National Institute of Standards and Technology (NIST), Lawrence E. Basham III. The Advanced Encryption Standard Algorithm Validation Suite (AESAVS). 15th of November 2002. [URL](https://csrc.nist.gov/CSRC/media/Projects/Cryptographic-Algorithm-Validation-Program/documents/aes/AESAVS.pdf), last accessed 24th of November 2026.
[^3]: Joan Daemen and Vincent Rijmen. The Design of Rijndael: The Advanced Encryption Standard (AES). ISBN: 3-662-60769-7
[^4]: National Institute of Standards and Technology (NIST), Morris Dworkin. Recommendation for Block Cipher Modes of Operation: Methods and Techniques. NIST Special Publication 800-38A, December 2001. [DOI](https://doi.org/10.6028/NIST.SP.800-38A)
