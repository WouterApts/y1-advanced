import CoreBluetooth
import Foundation

/// `Y1Transport` on CoreBluetooth. It only moves bytes: every protocol decision (what to read, write and when) stays in
/// `Y1Connection`, which is shared with the tests.
///
/// Differences from Android's GATT that matter here:
/// - iOS has no device address. A machine's id is the `CBPeripheral.identifier` UUID, which is stable per phone.
/// - iOS negotiates the MTU on its own; `maximumWriteLength(for: .withResponse)` stands in for MTU − 3.
/// - The Bluetooth permission prompt appears the first time a `CBCentralManager` is made. Android asks only when the
///   user taps Allow access, so the manager is made in `requestAccess()` unless access was already given.
@MainActor
final class CoreBluetoothTransport: NSObject, Y1Transport {
    weak var events: Y1TransportEvents?

    private var central: CBCentralManager?
    private var seen: [UUID: CBPeripheral] = [:]
    private var peripheral: CBPeripheral?
    private var characteristics: [String: CBCharacteristic] = [:]
    /// Characteristics with a read on the way. CoreBluetooth answers reads and notifications through the same call,
    /// and the connection reads fff2 and fff3 right after subscribing to them.
    private var pendingReads: [String: Int] = [:]
    private var servicesLeft = 0
    private var discoveryFailed = false

    override init() {
        super.init()
        if CBCentralManager.authorization == .allowedAlways { requestAccess() }
    }

    /// Makes the central manager, which shows the system's Bluetooth prompt the first time.
    func requestAccess() {
        guard central == nil else { return }
        // Main queue, so every delegate call already runs on the main actor.
        central = CBCentralManager(delegate: self, queue: .main, options: [CBCentralManagerOptionShowPowerAlertKey: false])
    }

    /// True once the user has said no; only the Settings app can change it then.
    var accessDenied: Bool {
        let answer = CBCentralManager.authorization
        return answer == .denied || answer == .restricted
    }

    var radio: Radio {
        guard let central else { return accessDenied ? .Permission : CBCentralManager.authorization == .notDetermined ? .Permission : .Off }
        return switch central.state {
        case .poweredOn: .On
        case .poweredOff, .resetting: .Off
        case .unauthorized: .Permission
        case .unsupported: .Missing
        // Unknown is the short time before the first state update. Treat it as asking for permission, which shows
        // the same "Allow Bluetooth" panel Android shows before the user answers.
        case .unknown: CBCentralManager.authorization == .notDetermined ? .Permission : .Off
        @unknown default: .Missing
        }
    }

    private static func uuid(_ short: String) -> CBUUID { CBUUID(string: short) }
    nonisolated private static func key(_ service: String, _ id: String) -> String { "\(service.lowercased())/\(id.lowercased())" }
    nonisolated private static func short(_ uuid: CBUUID) -> String { uuid.uuidString.lowercased() }

    func connectedMachines() -> [NearbyY1] {
        guard let central, central.state == .poweredOn else { return [] }
        return central.retrieveConnectedPeripherals(withServices: [Self.uuid(Y1Uuid.control), Self.uuid(Y1Uuid.advertised)])
            .map { found in
                seen[found.identifier] = found
                return NearbyY1(id: found.identifier.uuidString, name: found.name ?? "Y1")
            }
    }

    func startScan() {
        guard let central, central.state == .poweredOn else { return }
        // No service filter: Android scans by name prefix too, and a Y1 does not always advertise its services.
        central.scanForPeripherals(withServices: nil, options: [CBCentralManagerScanOptionAllowDuplicatesKey: false])
    }

    func stopScan() {
        if let central, central.state == .poweredOn, central.isScanning { central.stopScan() }
    }

    func connect(_ id: String) -> Bool {
        guard let central, let uuid = UUID(uuidString: id) else { return false }
        let target = seen[uuid] ?? central.retrievePeripherals(withIdentifiers: [uuid]).first
        guard let target else { return false }
        peripheral = target
        characteristics = [:]
        target.delegate = self
        central.connect(target, options: nil)
        return true
    }

    func disconnect() {
        if let peripheral { central?.cancelPeripheralConnection(peripheral) }
        peripheral = nil
        characteristics = [:]
        pendingReads = [:]
    }

    func discoverServices() -> Bool {
        guard let peripheral, peripheral.state == .connected else { return false }
        discoveryFailed = false
        peripheral.discoverServices(nil)
        return true
    }

    func hasCharacteristic(_ service: String, _ id: String) -> Bool { characteristics[Self.key(service, id)] != nil }

    func canWrite(_ service: String, _ id: String) -> Bool {
        characteristics[Self.key(service, id)]?.properties.contains(.write) == true
    }

    func read(_ service: String, _ id: String) -> Bool {
        guard let peripheral, let found = characteristics[Self.key(service, id)], found.properties.contains(.read) else { return false }
        pendingReads[id.lowercased(), default: 0] += 1
        peripheral.readValue(for: found)
        return true
    }

    func write(_ service: String, _ id: String, _ value: [UInt8]) -> Bool {
        guard let peripheral, let found = characteristics[Self.key(service, id)], found.properties.contains(.write) else { return false }
        peripheral.writeValue(Data(value), for: found, type: .withResponse)
        return true
    }

    func subscribe(_ service: String, _ id: String) -> Bool {
        guard let peripheral, let found = characteristics[Self.key(service, id)],
              !found.properties.isDisjoint(with: [.notify, .indicate]) else { return false }
        peripheral.setNotifyValue(true, for: found)
        return true
    }

    func maximumWriteLength() -> Int { peripheral?.maximumWriteValueLength(for: .withResponse) ?? 20 }
}

/// A CoreBluetooth object handed from a delegate call to the main actor.
///
/// Swift cannot prove this safe, because CoreBluetooth's classes are not `Sendable`. It is safe here: the central is
/// made with `queue: .main`, so every delegate call already runs on the main thread, and `MainActor.assumeIsolated`
/// stops the app if that ever changes. Nothing keeps the object off the main thread afterwards.
private struct OnMainQueue<Object>: @unchecked Sendable {
    let object: Object
    init(_ object: Object) { self.object = object }
}

extension CoreBluetoothTransport: CBCentralManagerDelegate {
    nonisolated func centralManagerDidUpdateState(_ central: CBCentralManager) {
        MainActor.assumeIsolated { events?.radioChanged() }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral,
                                    advertisementData: [String: Any], rssi RSSI: NSNumber) {
        guard let name = (advertisementData[CBAdvertisementDataLocalNameKey] as? String) ?? peripheral.name else { return }
        let found = OnMainQueue(peripheral)
        MainActor.assumeIsolated {
            let peripheral = found.object
            seen[peripheral.identifier] = peripheral
            // Y1Connection keeps only names that start with the Nisplay prefix.
            events?.discovered(NearbyY1(id: peripheral.identifier.uuidString, name: name))
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        let id = peripheral.identifier
        MainActor.assumeIsolated {
            guard isCurrent(id) else { return }
            events?.connected()
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        let id = peripheral.identifier
        MainActor.assumeIsolated {
            guard isCurrent(id) else { return }
            self.peripheral = nil
            events?.disconnected(error: error?.localizedDescription ?? "connect failed")
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        let id = peripheral.identifier
        MainActor.assumeIsolated {
            // A disconnect we asked for has already cleared `peripheral`, and Y1Connection has already moved on.
            guard isCurrent(id) else { return }
            self.peripheral = nil
            characteristics = [:]
            pendingReads = [:]
            events?.disconnected(error: error?.localizedDescription)
        }
    }

    /// Whether a delegate call is about the machine this transport is connected or connecting to.
    private func isCurrent(_ id: UUID) -> Bool { peripheral?.identifier == id }
}

extension CoreBluetoothTransport: CBPeripheralDelegate {
    nonisolated func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        let id = peripheral.identifier
        MainActor.assumeIsolated {
            guard isCurrent(id), let peripheral = self.peripheral else { return }
            let services = peripheral.services ?? []
            if error != nil || services.isEmpty {
                events?.servicesDiscovered(ok: false)
                return
            }
            servicesLeft = services.count
            services.forEach { peripheral.discoverCharacteristics(nil, for: $0) }
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        let id = peripheral.identifier
        let discovered = OnMainQueue(service)
        MainActor.assumeIsolated {
            guard isCurrent(id) else { return }
            let service = discovered.object
            if error != nil { discoveryFailed = true }
            for found in service.characteristics ?? [] {
                characteristics[Self.key(Self.short(service.uuid), Self.short(found.uuid))] = found
            }
            servicesLeft -= 1
            // Android answers once, after the whole table is known. Do the same.
            if servicesLeft == 0 { events?.servicesDiscovered(ok: !discoveryFailed) }
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        let at = monotonicMillis()
        let id = peripheral.identifier
        let uuid = Self.short(characteristic.uuid)
        let value = characteristic.value.map(Array.init) ?? []
        MainActor.assumeIsolated {
            guard isCurrent(id) else { return }
            // The first value after a read answers the read; anything else is a notification.
            if let waiting = pendingReads[uuid], waiting > 0 {
                pendingReads[uuid] = waiting - 1
                events?.read(uuid, value: value, ok: error == nil)
            } else if error == nil {
                events?.notified(uuid, value: value, at: at)
            }
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didWriteValueFor characteristic: CBCharacteristic, error: Error?) {
        let at = monotonicMillis()
        let id = peripheral.identifier
        let uuid = Self.short(characteristic.uuid)
        MainActor.assumeIsolated {
            guard isCurrent(id) else { return }
            events?.wrote(uuid, ok: error == nil, at: at)
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic,
                                error: Error?) {
        let id = peripheral.identifier
        let uuid = Self.short(characteristic.uuid)
        let notifying = characteristic.isNotifying
        MainActor.assumeIsolated {
            guard isCurrent(id) else { return }
            events?.subscribed(uuid, ok: error == nil && notifying)
        }
    }
}
