import chisel3._
import chisel3.util._

class Controller(keySize: Int = 128, mode: ModeEnum.Value = ModeEnum.ECB, frequency: Int = 100000000, baudRate: Int = 115200) extends Module {
  val io = IO(new Bundle {
    val txd = Output(UInt(1.W))
    val rxd = Input(UInt(1.W))
  })
  
  val uart = Module (new UART(frequency, baudRate))
  io.txd := uart.io.txd
  uart.io.rxd := io.rxd

  //Standard values upon initalisation for the UART
  uart.io.outboxChannel.valid := false.B
  uart.io.outboxChannel.bits := 0.U(8.W)
  uart.io.inboxChannel.ready := false.B

  val decrypt = RegInit(false.B)

  //Input to be encrypted/decrypted
  val inputState = Reg(UInt(128.W))
  val inputByteCounter = RegInit(0.U(4.W))

  //Output once it has been encrypted/decrypted
  val outputState = Reg(UInt(128.W))
  val outputByteCounter = RegInit(0.U(4.W))

  val keyByteCounter = RegInit(0.U((log2Ceil((keySize/8)-1)).W))
  val key = Reg(UInt(keySize.W))

  val numberOfStates = Reg(UInt(32.W))
  val numberOfStatesReceived = RegInit(1.U(32.W))
  val numberOfStatesByteCounter = RegInit(0.U(2.W))

  val iv = Reg(UInt(128.W))
  val first = RegInit(true.B)

  val fsmState = RegInit(ControllerStatesEnum.Header)

  val aesInputReady = WireDefault(false.B)
  val aesInputValid = RegInit(false.B)
  val aesInputFire  = Wire(Bool())
  
  val aesOutputReady = RegInit(false.B)
  val aesOutputValid = Wire(Bool())
  val aesOutputFire  = Wire(Bool())

  aesInputFire := aesInputValid && aesInputReady
  aesOutputFire := aesOutputValid && aesOutputReady

  val uartSending = RegInit(false.B)
  aesOutputReady := !uartSending

  //Create correct aes module for the operating mode
  mode match {
    case ModeEnum.ECB =>
      val aes = Module (new AES(keySize))
      aes.io.key := key
      aes.io.decrypt := decrypt
      //ready valid handshake for input
      aes.io.in.bits := inputState
      aes.io.in.valid := aesInputValid
      aesInputReady := aes.io.in.ready
      //ready valid handshake for output
      when (aes.io.out.fire) {
        outputState := aes.io.out.bits
      }
      aes.io.out.ready := aesOutputReady
      aesOutputValid := aes.io.out.valid
    case ModeEnum.OFB =>
      val aes = Module (new AESOFB(keySize))
      aes.io.key := key
      aes.io.in.bits.first := first
      aes.io.iv := iv
      //ready valid handshake for input
      aes.io.in.bits.data := inputState
      aes.io.in.valid := aesInputValid
      aesInputReady := aes.io.in.ready
      //ready valid handshake for output
      when (aes.io.out.fire) {
        outputState := aes.io.out.bits
      }
      aes.io.out.ready := aesOutputReady
      aesOutputValid := aes.io.out.valid
    case ModeEnum.CFB8 =>
      val aes = Module (new AESCFB(keySize, 8))
      aes.io.key := key
      aes.io.decrypt := decrypt
      aes.io.in.bits.first := first
      aes.io.iv := iv
      //ready valid handshake for input
      aes.io.in.bits.data := inputState
      aes.io.in.valid := aesInputValid
      aesInputReady := aes.io.in.ready
      //ready valid handshake for output
      when (aes.io.out.fire) {
        outputState := aes.io.out.bits
      }
      aes.io.out.ready := aesOutputReady
      aesOutputValid := aes.io.out.valid
    case ModeEnum.CFB128 =>
      val aes = Module (new AESCFB(keySize, 128))
      aes.io.key := key
      aes.io.decrypt := decrypt
      aes.io.in.bits.first := first
      aes.io.iv := iv
      //ready valid handshake for input
      aes.io.in.bits.data := inputState
      aes.io.in.valid := aesInputValid
      aesInputReady := aes.io.in.ready
      //ready valid handshake for output
      when (aes.io.out.fire) {
        outputState := aes.io.out.bits
      }
      aes.io.out.ready := aesOutputReady
      aesOutputValid := aes.io.out.valid
    case ModeEnum.CBC =>
      val aes = Module (new AESCBC(keySize))
      aes.io.key := key
      aes.io.decrypt := decrypt
      aes.io.in.bits.first := first
      aes.io.iv := iv
      //ready valid handshake for input
      aes.io.in.bits.data := inputState
      aes.io.in.valid := aesInputValid
      aesInputReady := aes.io.in.ready
      //ready valid handshake for output
      when (aes.io.out.fire) {
        outputState := aes.io.out.bits
      }
      aes.io.out.ready := aesOutputReady
      aesOutputValid := aes.io.out.valid
  }

  //Received 128-bit state from AES
  when(aesOutputFire) {
    uartSending := true.B
    outputByteCounter := 0.U
  }

  //Set bytes to transmit via UART
  uart.io.outboxChannel.valid := uartSending
  uart.io.outboxChannel.bits := (outputState >> (120.U - (outputByteCounter << 3)))(7, 0)

  //Transmitted one byte
  when(uart.io.outboxChannel.fire) {
    when(outputByteCounter === 15.U) {
      uartSending := false.B
      outputByteCounter := 0.U
    }.otherwise {
      outputByteCounter := outputByteCounter + 1.U
    }
  }

  switch(fsmState) {
    is(ControllerStatesEnum.Header) {
      uart.io.inboxChannel.ready := true.B
    }
    is(ControllerStatesEnum.NumberOfStates) {
      uart.io.inboxChannel.ready := true.B
    }
    is(ControllerStatesEnum.Key) {
      uart.io.inboxChannel.ready := true.B
    }
    is(ControllerStatesEnum.IV) {
      uart.io.inboxChannel.ready := true.B
    }
    is(ControllerStatesEnum.Data) {
      uart.io.inboxChannel.ready := !aesInputValid
    }
  }

  //When UART has received byte FSM
  when (uart.io.inboxChannel.fire) {
    switch (fsmState) {
      is (ControllerStatesEnum.Header) {
        decrypt := uart.io.inboxChannel.bits(0)
        fsmState := ControllerStatesEnum.NumberOfStates
      }
      is (ControllerStatesEnum.NumberOfStates) {
        numberOfStates := Cat(numberOfStates(23, 0), uart.io.inboxChannel.bits)
        
        when (numberOfStatesByteCounter === 3.U) {
          numberOfStatesByteCounter := 0.U
          fsmState := ControllerStatesEnum.Key
        }.otherwise {
          numberOfStatesByteCounter := numberOfStatesByteCounter + 1.U
        }
      }
      is (ControllerStatesEnum.Key) {
        key := Cat(key((keySize-8), 0), uart.io.inboxChannel.bits)

        when (keyByteCounter === ((keySize/8)-1).U) {
          keyByteCounter := 0.U
          mode match {
            case ModeEnum.ECB =>
              fsmState := ControllerStatesEnum.Data
            case _ =>
              fsmState := ControllerStatesEnum.IV
          }
        }.otherwise {
          keyByteCounter := keyByteCounter + 1.U
        }
      }
      is (ControllerStatesEnum.IV) {
        iv := Cat(iv(121, 0), uart.io.inboxChannel.bits)

        when (inputByteCounter === 15.U) {
          inputByteCounter := 0.U
          fsmState := ControllerStatesEnum.Data
          first := true.B
        }.otherwise {
          inputByteCounter := inputByteCounter + 1.U
        }
      }
      is (ControllerStatesEnum.Data) {
        // Only receive bytes when AES is not waiting for a state
        when(!aesInputValid) {
          when(uart.io.inboxChannel.fire) {
            inputState := Cat(inputState(119, 0), uart.io.inboxChannel.bits)

            when(inputByteCounter === 15.U) {
              inputByteCounter := 0.U
              aesInputValid := true.B
            }.otherwise {
              inputByteCounter := inputByteCounter + 1.U
            }
          }
        }.otherwise {
          // Wait until AES accepts the complete state
          when(aesInputFire) {
            aesInputValid := false.B

            when(numberOfStatesReceived === numberOfStates) {
              numberOfStatesReceived := 1.U
              fsmState := ControllerStatesEnum.Header
            }.otherwise {
              numberOfStatesReceived := numberOfStatesReceived + 1.U
            }

            when(first) {
              first := false.B
            }
          }
        }
      }
    }
  }
}