import chisel3._
import chisel3.util._

object ModeEnum extends Enumeration {
  val ECB, OFB, CFB8, CFB128, CBC = Value
}