import chisel3._
import chisel3.util._

class Buffer extends Module {
  val io = IO(new Bundle {
    val in = Flipped (new UartIO ())
    val out = new UartIO ()
  })
  
  object StateEnum extends ChiselEnum {
    val empty , full = Value
  }
  
  import StateEnum._
  
  val stateReg = RegInit (empty)
  val dataReg = RegInit (0.U(8.W))
  
  io.in. ready := stateReg === empty
  io.out. valid := stateReg === full
  
  when( stateReg === empty) {
    when(io.in.valid) {
      dataReg := io.in.bits
      stateReg := full
    }
  } . otherwise { // full
    when(io.out.ready) {
      stateReg := empty
    }
  }
  
  io.out.bits := dataReg
}