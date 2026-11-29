import chisel3._
import chisel3.util._

object ControllerStatesEnum extends ChiselEnum {
  val Header, NumberOfStates, Key, IV, Data = Value
}