import chisel3._
import chisel3.util._

object Main extends App {
  val keySize = args.lift(0)
    .flatMap(_.toIntOption)
    .filter(size => Set(128, 192, 256).contains(size))
    .getOrElse {
      throw new IllegalArgumentException(
        s"Invalid or missing key size: ${args.lift(1).getOrElse("<missing>")}\n" +
        "Valid key sizes: 128, 192, 256"
      )
    }

  val mode = args.lift(1)
    .filter(arg => ModeEnum.values.exists(_.toString == arg))
    .map(ModeEnum.withName)
    .getOrElse {
      throw new IllegalArgumentException(
      s"Invalid or missing operating mode: ${args.headOption.getOrElse("<missing>")}\n" +
      s"Valid operating modes: ${ModeEnum.values.mkString(", ")}\n" +
      "Usage: sbt \"run <mode>\""
      )
    }

  val frequency = args.lift(2)
    .flatMap(_.toIntOption)
    .filter(_ > 0)
    .getOrElse(100000000)

  val baudRate = args.lift(3)
    .flatMap(_.toIntOption)
    .filter(_ > 0)
    .getOrElse(115200)

  println(s"Selected key size: $keySize")
  println(s"Selected mode: $mode")
  println(s"Selected frequency: $frequency")
  println(s"Selected baud rate: $baudRate")
  
  emitVerilog(new Controller(keySize, mode, frequency, baudRate))
}