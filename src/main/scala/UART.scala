import chisel3._
import chisel3.util._

class UART(frequency: Int, baudRate: Int) extends Module {
  val io = IO(new Bundle {
    val txd = Output (UInt (1.W))
    val rxd = Input(UInt (1.W))
    val inboxChannel = new UartIO()
    val outboxChannel = Flipped(new UartIO())
  })
  
  val tx = Module (new BufferedTx (frequency , baudRate ))
  val rx = Module (new Rx(frequency , baudRate ))

  io.txd := tx.io.txd
  rx.io.rxd := io.rxd
  tx.io.channel <> io.outboxChannel
  io.inboxChannel <> rx.io.channel
}