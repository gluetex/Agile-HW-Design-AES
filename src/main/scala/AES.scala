import chisel3._
import chisel3.util._

//Full AES encryption of one 128-bit block: KeyExpansion + AESEncrypt.
//
//The round keys are calculated from io.key without any clock cycles, so io.key
//has to stay the same while a block is being encrypted (same as roundKeys in AESEncrypt).
//Everything else works like in AESEncrypt: Nr + 1 cycles from in.fire to out.valid.
class AES(val keySize: Int = 128) extends Module {
  val io = IO(new Bundle {
    val key = Input(UInt(keySize.W)) //byte 0 of the key is the MSB, like in the NIST hex strings
    val decrypt = Input(Bool())
    val in = Flipped(Decoupled(UInt(128.W))) //plaintext
    val out = Decoupled(UInt(128.W))         //ciphertext
  })

  val keyExpansion = Module(new KeyExpansion(keySize))
  val encrypt = Module(new AESEncrypt(keySize))
  val decrypt = Module(new AESDecrypt(keySize))

  keyExpansion.io.key := io.key

  encrypt.io.roundKeys := keyExpansion.io.roundKeys
  encrypt.io.in.valid := io.in.valid && !io.decrypt
  encrypt.io.in.bits := io.in.bits
  decrypt.io.roundKeys := keyExpansion.io.roundKeys
  decrypt.io.in.valid := io.in.valid && io.decrypt
  decrypt.io.in.bits := io.in.bits
  io.in.ready := Mux(io.decrypt, decrypt.io.in.ready, encrypt.io.in.ready)

  io.out.valid := Mux(io.decrypt, decrypt.io.out.valid, encrypt.io.out.valid)
  io.out.bits := Mux(io.decrypt, decrypt.io.out.bits, encrypt.io.out.bits)
  encrypt.io.out.ready := io.out.ready && !io.decrypt
  decrypt.io.out.ready := io.out.ready && io.decrypt
}
